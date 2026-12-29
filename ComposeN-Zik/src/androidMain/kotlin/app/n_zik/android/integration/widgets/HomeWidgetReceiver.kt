package app.n_zik.android.integration.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.MediaVisibilitySnapshot
import app.n_zik.android.integration.widgets.appearance.widgetArtworkPalette
import app.n_zik.android.integration.widgets.appearance.widgetBadges
import app.n_zik.android.integration.widgets.appearance.widgetLikedIcon
import app.n_zik.android.data.recommendations.currentHomeAccountIdentity
import app.n_zik.android.data.recommendations.HomeAccountIdentity
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.QUICK_ACCESS_SIZE
import app.n_zik.android.feature.home.screen.shortcuts.invalidateWidgetSelection
import app.n_zik.android.feature.home.screen.shortcuts.widgetContentRevision
import app.n_zik.android.feature.home.screen.shortcuts.widgetSelectionFresh
import app.n_zik.android.feature.home.screen.shortcuts.widgetShortcutSnapshot
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.backup.startup.isLibraryReady
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.models.Song
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.pauseListenHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.Innertube
import app.n_zik.android.integration.widgets.home.HomeWidgetItem
import app.n_zik.android.integration.widgets.home.MAX_WIDGET_SONGS
import app.n_zik.android.integration.widgets.home.homeWidgetViews
import app.n_zik.android.integration.widgets.home.prepareHomeWidgetItems
import app.n_zik.android.integration.widgets.home.widgetCards
import app.n_zik.android.integration.widgets.playback.WidgetTimingUpdate
import app.n_zik.android.integration.widgets.playback.publishPlaybackWidget
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager

class QuickAccessWidgetReceiver : HomeWidgetReceiver()
class QuickPicksWidgetReceiver : HomeWidgetReceiver()

abstract class HomeWidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val pending = goAsync()
        val app = context.applicationContext
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            try {
                val kind = if (this@HomeWidgetReceiver is QuickPicksWidgetReceiver) HomeWidget.PICKS else HomeWidget.ACCESS
                if (withTimeoutOrNull(8000) { refreshInstalledHomeWidgets(app, appWidgetManager, kind) } != true) {
                    PlaylistWidgetRefreshWorker.schedule(app)
                }
            } finally {
                pending?.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }
}

internal suspend fun observeWidgetPlaylists(context: Context) {
    val owner = ProfileWorkOwner.capture(context) ?: return
    collectWidgetPlaylistChanges(Database.observeSavedPlaylistChanges(), { ProfileWorkOwner.isBound(context, owner) }) {
        val manager = AppWidgetManager.getInstance(context)
        val playlists = manager.getAppWidgetIds(ComponentName(context, PlaylistWidgetReceiver::class.java))
        if (playlists.isEmpty() && HomeWidget.ACCESS.installed(context, manager).isEmpty()) return@collectWidgetPlaylistChanges
        if (!refreshInstalledHomeWidgets(context, manager, HomeWidget.ACCESS)) {
            PlaylistWidgetRefreshWorker.schedule(context)
        } else if (ProfileWorkOwner.isBound(context, owner)) {
            PlaylistWidgetManager.refreshIdleWidgets(context, manager, playlists)
        }
    }
}

@OptIn(FlowPreview::class)
internal suspend fun collectWidgetPlaylistChanges(
    changes: Flow<Set<String>>,
    current: () -> Boolean,
    refresh: suspend () -> Unit,
) {
    changes.filter { current() }
        .onEach { invalidateWidgetSelection() }
        .debounce(150L)
        .conflate()
        .collect {
            if (current()) try {
                refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("HomeWidget").w("Playlist refresh failed (%s)", error.javaClass.simpleName)
            }
        }
}

/** Repopulates all Home-backed widgets after a profile or shortcut change. */
internal fun refreshHomeWidgets(context: Context) {
    val app = context.applicationContext
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        val manager = AppWidgetManager.getInstance(app)
        val playlists = manager.getAppWidgetIds(ComponentName(app, PlaylistWidgetReceiver::class.java))
        if (!refreshInstalledHomeWidgets(app, manager)) {
            if (playlists.isNotEmpty() || HomeWidget.entries.any { it.installed(app, manager).isNotEmpty() }) {
                PlaylistWidgetRefreshWorker.schedule(app)
            }
            return@launch
        }
        PlaylistWidgetManager.refreshIdleWidgets(app, manager, playlists)
    }
}

/** Updates song rows when a new recommendation snapshot becomes available. */
internal fun refreshQuickPicksWidget(context: Context) {
    val app = context.applicationContext
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        val manager = AppWidgetManager.getInstance(app)
        if (!refreshInstalledHomeWidgets(app, manager, HomeWidget.PICKS) &&
            HomeWidget.PICKS.installed(app, manager).isNotEmpty()
        ) PlaylistWidgetRefreshWorker.schedule(app)
    }
}

private fun requestPlayerUpdate(context: Context) {
    if (!PlayerServiceModern.isRunning) return
    try {
        context.startService(Intent(context, PlayerServiceModern::class.java).apply {
            action = MusicWidgetReceiver.ACTION_UPDATE_WIDGET
        })
    } catch (error: Exception) {
        Timber.tag("HomeWidget").w("Cannot request playback state (%s)", error.javaClass.simpleName)
    }
}

internal suspend fun publishHomeWidgets(
    context: Context,
    manager: AppWidgetManager,
    playbackUpdate: Boolean = false,
    timingUpdates: MutableList<WidgetTimingUpdate>? = null,
) = withContext(NzikDispatchers.DATA) {
    val complete = refreshInstalledHomeWidgets(
        context, manager, playbackUpdate = playbackUpdate, timingUpdates = timingUpdates, ready = true,
    )
    if (!complete && playbackUpdate) PlaylistWidgetRefreshWorker.schedule(context)
    complete
}

private suspend fun refreshInstalledHomeWidgets(
    context: Context,
    manager: AppWidgetManager,
    requested: HomeWidget? = null,
    playbackUpdate: Boolean = false,
    timingUpdates: MutableList<WidgetTimingUpdate>? = null,
    ready: Boolean = context.isLibraryReady(),
): Boolean = try {
    refreshHomeContent(context, manager, requested, playbackUpdate, timingUpdates, ready)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("HomeWidget").w("Cannot refresh widgets (%s)", error.javaClass.simpleName)
    false
}

private suspend fun refreshHomeContent(
    context: Context,
    manager: AppWidgetManager,
    requested: HomeWidget?,
    playbackUpdate: Boolean,
    timingUpdates: MutableList<WidgetTimingUpdate>?,
    ready: Boolean,
): Boolean {
    val profile = getActiveProfile(context)
    val scope = context.homeWidgetScope()
    val revision = widgetContentRevision
    fun current() = profile == getActiveProfile(context) && scope == context.homeWidgetScope()
    fun accessCurrent() = revision == widgetContentRevision && current()

    // A previous load may still own either mutex when the account changes.
    var retry = false
    val pending = HomeWidget.entries.filter { widget ->
        val cleared = widget.redactIfStale(context, manager, profile, scope, ::current)
        if (cleared == Publication.RETRY) retry = true
        cleared != Publication.SKIPPED || requested == null || requested == widget
    }
    if (!ready) return false
    var published = false
    for (widget in pending) {
        if (!current()) return true
        val valid = if (widget == HomeWidget.ACCESS) ::accessCurrent else ::current
        when (widget.publish(context, manager, playbackUpdate, timingUpdates, profile, scope, valid)) {
            Publication.PUBLISHED -> published = true
            Publication.RETRY -> retry = true
            Publication.SKIPPED -> Unit
        }
    }
    if (!current()) return true
    if (published && !playbackUpdate) requestPlayerUpdate(context)
    return !retry
}

internal data class HomeWidgetScope(
    val account: HomeAccountIdentity,
    val generation: Long,
    val source: QuickPicksRepository.Source,
    val historyPaused: Boolean,
)

private fun Context.homeWidgetScope() = HomeWidgetScope(
    currentHomeAccountIdentity(), Innertube.browseSessionGeneration.value,
    QuickPicksRepository.source(this), preferences.getBoolean(pauseListenHistoryKey, false),
)

internal data class HomeWidgetArtworkKey(
    val profile: String,
    val heart: Int,
    val accent: Int,
    val scope: HomeWidgetScope,
    val revision: Long = 0L,
    val online: Boolean? = null,
    val picks: List<Song>? = null,
    val visibility: MediaVisibilitySnapshot = MediaVisibility.current,
)

internal data class HomeWidgetShelf(
    val key: HomeWidgetArtworkKey,
    val shortcuts: List<HomeShortcut>,
    val items: List<HomeWidgetItem>,
    val selectionTimestamp: Long?,
) {
    fun reuseFor(
        playbackUpdate: Boolean,
        requested: HomeWidgetArtworkKey,
        now: Long = SystemClock.elapsedRealtime(),
    ): HomeWidgetShelf? = takeIf {
        playbackUpdate && key == requested && (selectionTimestamp == null || widgetSelectionFresh(selectionTimestamp, now))
    }
}

private enum class Publication { SKIPPED, PUBLISHED, RETRY }

private enum class HomeWidget(private val receiver: Class<out HomeWidgetReceiver>) {
    ACCESS(QuickAccessWidgetReceiver::class.java),
    PICKS(QuickPicksWidgetReceiver::class.java);

    private val mutex = Mutex()
    @Volatile private var shelf: HomeWidgetShelf? = null

    fun installed(context: Context, manager: AppWidgetManager): IntArray =
        manager.getAppWidgetIds(ComponentName(context, receiver))

    private suspend fun publishEach(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        current: () -> Boolean,
        update: suspend (Int) -> Unit,
    ): Publication {
        var failed = false
        for (id in ids) {
            if (!current()) return Publication.SKIPPED
            try {
                update(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("HomeWidget").w("Cannot publish %s (%s)", name, error.javaClass.simpleName)
                if (id in installed(context, manager)) failed = true
            }
        }
        return when {
            !current() -> Publication.SKIPPED
            failed -> Publication.RETRY
            else -> Publication.PUBLISHED
        }
    }

    suspend fun redactIfStale(
        context: Context,
        manager: AppWidgetManager,
        profile: String,
        scope: HomeWidgetScope,
        current: () -> Boolean,
    ): Publication {
        val key = shelf?.key
        if (key?.profile == profile && key.scope == scope &&
            (this == ACCESS || key.online == QuickPicksRepository.widgetOnline(context))
        ) return Publication.SKIPPED
        val ids = installed(context, manager)
        if (!current() || ids.isEmpty()) return Publication.SKIPPED
        shelf = null
        return try {
            val player = PlaylistWidgetManager.currentPlayer(context, profile)
            val palette = widgetArtworkPalette(context, player.artworkColors)
            publishEach(context, manager, ids, { shelf == null && current() }) { id ->
                manager.publishPlaybackWidget(id, manager.getAppWidgetOptions(id), null, { shelf == null && current() }) { options ->
                    homeWidgetViews(context, options, palette, emptyList(), this == PICKS, player)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("HomeWidget").w("Cannot clear %s (%s)", name, error.javaClass.simpleName)
            if (current() && installed(context, manager).any { it in ids }) Publication.RETRY else Publication.SKIPPED
        }
    }

    suspend fun publish(
        context: Context,
        manager: AppWidgetManager,
        playbackUpdate: Boolean,
        timingUpdates: MutableList<WidgetTimingUpdate>?,
        profile: String,
        scope: HomeWidgetScope,
        current: () -> Boolean,
    ): Publication = mutex.withLock {
        if (!current()) return@withLock Publication.SKIPPED
        val ids = installed(context, manager)
        if (ids.isEmpty()) {
            shelf = null
            return@withLock Publication.SKIPPED
        }
        try {
            publishCurrentShelf(context, manager, ids, profile, scope, playbackUpdate, timingUpdates, current)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("HomeWidget").w("Could not update %s (%s)", name, error.javaClass.simpleName)
            if (current()) Publication.RETRY else Publication.SKIPPED
        }
    }

    private suspend fun publishCurrentShelf(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        profile: String,
        scope: HomeWidgetScope,
        playbackUpdate: Boolean,
        timingUpdates: MutableList<WidgetTimingUpdate>?,
        current: () -> Boolean,
    ): Publication {
        val player = PlaylistWidgetManager.currentPlayer(context, profile)
        val palette = widgetArtworkPalette(context, player.artworkColors)
        val online = if (this == PICKS) QuickPicksRepository.widgetOnline(context) else null
        val visibility = MediaVisibility.current
        fun valid() = visibility === MediaVisibility.current && current() &&
            (online == null || online == QuickPicksRepository.widgetOnline(context))
        // Reuse artwork only after applying the same availability checks as a tap.
        val songs = if (this == PICKS) QuickPicksRepository.widgetSongs(context).take(MAX_WIDGET_SONGS) else null
        val key = HomeWidgetArtworkKey(
            profile, context.widgetLikedIcon(), palette.accent.toArgb(), scope,
            if (this == ACCESS) widgetContentRevision else 0L, online, songs,
        )
        val content = resolveShelf(context, key, playbackUpdate, ::valid) ?: return Publication.RETRY
        if (!valid()) return Publication.RETRY
        val decorated = decorateItems(context, content, palette)
        if (!valid()) return Publication.RETRY
        shelf = content
        val result = publishEach(context, manager, ids, { shelf === content && valid() }) { id ->
            manager.publishPlaybackWidget(
                id, manager.getAppWidgetOptions(id), timingUpdates,
                stillCurrent = { shelf === content && valid() },
            ) { options ->
                homeWidgetViews(context, options, palette, decorated, this == PICKS, player)
            }
        }
        return if (result == Publication.SKIPPED && shelf === content && current()) Publication.RETRY else result
    }

    private suspend fun resolveShelf(
        context: Context,
        key: HomeWidgetArtworkKey,
        playbackUpdate: Boolean,
        valid: () -> Boolean,
    ): HomeWidgetShelf? {
        val songs = key.picks
        val profile = key.profile
        return shelf?.reuseFor(playbackUpdate, key) ?: run {
            val selection = if (this == ACCESS) widgetShortcutSnapshot(context, recommendationsOnly = false) else null
            val shortcuts = songs?.map { HomeShortcut("quickPick", it.id, it.title, it.thumbnailUrl) }
                ?: requireNotNull(selection).items.take(QUICK_ACCESS_SIZE)
            if (!valid()) return null
            val cards = widgetCards(context, profile, shortcuts, key.accent)
            if (!valid()) return null
            if (cards.size != shortcuts.size) return null
            HomeWidgetShelf(
                key, shortcuts, prepareHomeWidgetItems(context, cards, songs?.map { it.cleanArtistsText() }),
                selection?.timestamp,
            )
        }
    }

    private suspend fun decorateItems(
        context: Context,
        content: HomeWidgetShelf,
        palette: ColorPalette,
    ): List<HomeWidgetItem> {
        val badges = widgetBadges(context, content.shortcuts)
        return withContext(NzikDispatchers.MEDIA) {
            content.items.mapIndexed { index, item ->
                val badge = badges[index]
                if (badge.empty) item else {
                    val copy = item.artwork.copy(Bitmap.Config.ARGB_8888, true) ?: return@mapIndexed item
                    badge.draw(context, copy, palette)
                    item.copy(artwork = copy)
                }
            }
        }
    }
}
