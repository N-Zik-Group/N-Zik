package app.n_zik.android.repository

import java.lang.ref.WeakReference
import kotlin.time.Duration.Companion.days
import android.content.Context
import android.os.SystemClock
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.components.settings.accounts.isYouTubeLoggedIn
import app.n_zik.android.components.ui.screens.home.feed.state.currentHomeAccountIdentity
import app.n_zik.android.components.ui.screens.home.loading.HomeAccountIdentity
import app.n_zik.android.components.ui.screens.home.quickpicks.recommendations.QUICK_PICKS_GRID_ROWS
import app.n_zik.android.components.ui.screens.home.quickpicks.recommendations.fillQuickPicksRecommendationSlots
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.metadata.EXPLICIT_PREFIX
import app.n_zik.android.core.metadata.hasExplicitPrefix
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.profiles.getActiveProfile
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.core.settings.getEnum
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.playEventsTypeKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.quickPicsRelatedPageKey
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.preferences.LocalRecommandationsNumber
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.session.selection.retainScannedAutoSongs
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatchedImport
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.media.asSong
import app.n_zik.android.widget.refreshQuickPicksWidget
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.relatedPage

/** Home publishes progressive slots. Other surfaces reuse their order, including a manual reshuffle. */
object QuickPicksRepository {
    private const val TAG = "QuickPicksRepository"
    private const val CACHE_EXPIRATION = 30 * 60 * 1000L
    private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)
    private val loading = Mutex()

    internal data class Source(
        val type: PlayEventsType,
        val count: Int,
        val parentalControl: Boolean,
    ) {
        fun history(database: Database) = when (type) {
            PlayEventsType.MostPlayed -> database.eventTable
                .findSongsMostPlayedBetween(from = 18250.days.inWholeMilliseconds, limit = count)
            PlayEventsType.LastPlayed -> database.eventTable.findSongsLastPlayed(limit = count)
            PlayEventsType.CasualPlayed -> database.eventTable.findSongsMostPlayedBetween(from = 0, limit = 100)
        }

        private fun allows(song: Song) = !song.isUnmatchedImport &&
            (!parentalControl || (!song.title.hasExplicitPrefix() && !song.title.startsWith(EXPLICIT_PREFIX, true)))

        fun select(songs: List<Song>, previous: List<Song>): List<Song> {
            val candidates = songs.filter(::allows).distinctBy(Song::id)
            if (type != PlayEventsType.CasualPlayed) return candidates.take(count)
            val byId = candidates.associateBy(Song::id)
            val retained = previous.mapNotNull { byId[it.id] }
            return if (retained.size == minOf(count, candidates.size)) retained else candidates.shuffled().take(count)
        }

        fun slots(
            previous: List<Song?>,
            history: List<Song>,
            suggestions: List<Song>,
            historyPending: Boolean,
            onlinePending: Boolean,
            revision: Int = 0,
            initialSlots: Int = 2 * QUICK_PICKS_GRID_ROWS,
        ): List<Song?> = fillQuickPicksRecommendationSlots(
            previous = previous,
            history = history.filter(::allows),
            online = suggestions.filter(::allows),
            historyPending = historyPending,
            onlinePending = onlinePending,
            keepFirstHistorySong = type != PlayEventsType.CasualPlayed,
            seed = history.map(Song::id).hashCode() xor revision,
            initialSlots = initialSlots,
        )
    }

    private data class Owner(
        val account: HomeAccountIdentity,
        val generation: Long,
        val profile: String,
        val source: Source,
        val online: Boolean,
    )

    private class Snapshot(
        val owner: Owner,
        val songs: List<Song>,
        val history: List<Song>,
        val pending: Boolean,
        val timestamp: Long = SystemClock.elapsedRealtime(),
    ) {
        fun usable(owner: Owner, widget: Boolean = false) = this.owner == owner &&
            (widget || pending || songs.isNotEmpty()) &&
            SystemClock.elapsedRealtime() - timestamp in 0L until
                (if (pending || songs.isEmpty()) 30_000L else CACHE_EXPIRATION)
    }

    private val snapshots = MutableStateFlow<Snapshot?>(null)
    private val snapshot get() = snapshots.value
    @Volatile private var playback: WeakReference<PlayerServiceModern.Binder>? = null

    @VisibleForTesting
    internal fun clearSnapshotForTests() {
        snapshots.update { null }
    }

    @Synchronized
    internal fun detach(binder: PlayerServiceModern.Binder) {
        if (playback?.get() === binder) playback = null
    }

    internal fun source(context: Context): Source {
        val prefs = context.preferences
        return Source(
            prefs.getEnum(playEventsTypeKey, PlayEventsType.MostPlayed),
            prefs.getEnum("LocalRecommandationsNumber", LocalRecommandationsNumber.SixQ).value,
            prefs.getBoolean(parentalControlEnabledKey, false),
        )
    }

    private fun owner(context: Context, online: Boolean) = Owner(
        currentHomeAccountIdentity(), Innertube.browseSessionGeneration.value, getActiveProfile(context),
        source(context), online,
    )

    internal fun relatedSeed(history: List<Song>) = history.firstOrNull { !it.isLocal }?.id ?: "4NRXx6U8ABQ"

    internal fun previousHistory(source: Source): List<Song> {
        val context = appContext()
        val cached = snapshot ?: return emptyList()
        return cached.history.takeIf {
            source == cached.owner.source && cached.usable(owner(context, cached.owner.online))
        }.orEmpty()
    }

    @Synchronized
    internal fun publishHome(
        account: HomeAccountIdentity,
        generation: Long,
        profile: String,
        source: Source,
        online: Boolean,
        history: List<Song>,
        slots: List<Song?>,
        pending: Boolean,
    ) {
        val context = appContext()
        val expected = Owner(account, generation, profile, source, online)
        if (expected != owner(context, online)) return
        val previous = snapshot
        val songs = slots.filterNotNull()
        if (pending && songs.isEmpty() && previous?.usable(expected) == true) return
        snapshots.update { Snapshot(expected, songs, history, pending) }
        if (previous?.owner != expected || previous.songs != songs) refreshQuickPicksWidget(context)
    }

    /** Returns the current order without starting a network request for an automotive action. */
    fun currentSongs(online: Boolean): List<Song> =
        snapshot?.takeIf { it.usable(owner(appContext(), online)) }?.songs.orEmpty()

    internal suspend fun availableSongs(context: Context, songs: List<Song>): List<Song> {
        val access = AutoAccessPolicy(context, Database, MyDownloadHelper, playback?.get())
        return access.availableSongs(retainScannedAutoSongs(context, songs))
    }

    internal fun widgetOnline(context: Context) = NetworkQualityHelper.isNetworkConnected(context)

    /** Returns playable widget rows in the same order used to build the tap queue. */
    suspend fun widgetSongs(context: Context): List<Song> = withContext(NzikDispatchers.DATA) {
        context.awaitLibraryReady()
        fun current() = owner(context, widgetOnline(context))
        val expected = current()
        val songs = availableSongs(context, displaySongs(context, Database, expected, widget = true))
        if (expected == current()) songs else emptyList()
    }

    internal suspend fun browseSongs(context: Context, database: Database): List<Song> {
        val expected = owner(context, true)
        val songs = retainScannedAutoSongs(context, displaySongs(context, database, expected))
        return if (expected == owner(context, NetworkQualityHelper.isNetworkConnected(context))) songs else emptyList()
    }

    private suspend fun displaySongs(
        context: Context,
        database: Database,
        expected: Owner,
        widget: Boolean = false,
    ): List<Song> {
        val loaded = load(context, database, expected, widget)
        val current = snapshot ?: return loaded
        if (current.owner != expected) return emptyList()
        // Auto cannot insert missing grid slots after publishing a browse response.
        if (current.pending && expected.online) {
            withTimeoutOrNull(3_000L) {
                snapshots.first { it == null || it.owner != expected || !it.pending }
            }
        }
        return snapshot?.takeIf { it.owner == expected }?.songs.orEmpty()
    }

    /** Preloads the same snapshot used for an unopened Home. */
    @Synchronized
    internal fun refreshIfNeeded(binder: PlayerServiceModern.Binder) {
        playback = WeakReference(binder)
        scope.launch {
            val context = appContext()
            val prefs = context.preferences
            if (prefs.contains(quickPicsRelatedPageKey)) prefs.edit { remove(quickPicsRelatedPageKey) }
            try {
                load(context, Database, owner(context, NetworkQualityHelper.isNetworkConnected(context)))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "Could not preload Quick Picks")
            }
        }
    }

    private suspend fun load(
        context: Context,
        database: Database,
        expected: Owner,
        widget: Boolean = false,
    ): List<Song> {
        fun current() = expected == owner(context, NetworkQualityHelper.isNetworkConnected(context)) &&
            database.FILE_NAME == database.fileNameForProfile(expected.profile)
        if (!current()) return emptyList()
        snapshot?.takeIf { it.usable(expected, widget) }?.let { return it.songs }
        return loading.withLock {
            if (!current()) return@withLock emptyList()
            val previous = snapshot
            if (previous != null && previous.usable(expected, widget)) return@withLock previous.songs
            val source = expected.source
            val history = source.select(source.history(database).first(), previousHistory(source))
            val local = source.slots(emptyList(), history, emptyList(), false, expected.online)
            val suggestions = if (expected.online && current()) suggestions(history, ::current) else emptyList()
            val songs = source.slots(local, history, suggestions, false, false).filterNotNull()
            synchronized(this) {
                if (!current()) return@synchronized emptyList()
                // An in-flight cold load must never overwrite a newer progressive Home publication.
                if (previous !== snapshot) return@synchronized snapshot?.takeIf { it.owner == expected }?.songs.orEmpty()
                snapshots.update { Snapshot(expected, songs, history, pending = false) }
                songs
            }
        }
    }

    private suspend fun suggestions(history: List<Song>, current: () -> Boolean): List<Song> = coroutineScope {
        val login = isYouTubeLoggedIn() && Innertube.useLoginForBrowse
        val personalized = if (login) async {
            fetchSection("personalized", current) {
                YtMusic.getQuickPicks(setLogin = true, canContinue = current).getOrThrow().map { it.asSong }
            }
        } else null
        val related = fetchSection("related", current) {
            Innertube.relatedPage(videoId = relatedSeed(history), setLogin = login)
                ?.getOrThrow()?.songs.orEmpty().map { it.asSong }
        }
        personalized?.await().orEmpty() + related.orEmpty()
    }

    // Bound each provider attempt so a slow car network cannot stall discovery.
    private suspend fun <T> fetchSection(label: String, current: () -> Boolean, block: suspend () -> T): T? {
        suspend fun attempt() = withTimeoutOrNull(5_000) {
            if (!current()) return@withTimeoutOrNull null
            try {
                block().takeIf { current() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Timber.tag(TAG).w("%s failed (%s)", label, failure.javaClass.simpleName)
                null
            }
        }
        val first = attempt()
        if (first != null || !current()) return first
        delay(1_000)
        return attempt()
    }
}
