package app.n_zik.android.widget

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

import app.n_zik.android.components.ui.screens.home.quickpicks.HomeAccountIdentity
import app.n_zik.android.components.ui.screens.home.quickpicks.HomeShortcut
import app.n_zik.android.components.ui.screens.home.quickpicks.currentHomeAccountIdentity
import app.n_zik.android.components.ui.screens.home.quickpicks.QUICK_ACCESS_SIZE
import app.n_zik.android.components.ui.screens.home.quickpicks.invalidateWidgetSelection
import app.n_zik.android.components.ui.screens.home.quickpicks.widgetContentRevision
import app.n_zik.android.components.ui.screens.home.quickpicks.widgetSelectionFresh
import app.n_zik.android.components.ui.screens.home.quickpicks.widgetShortcutSnapshot
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.backup.LibraryStartupException
import app.n_zik.android.core.backup.isLibraryReady
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.repository.QuickPicksRepository
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.pauseListenHistoryKey
import app.n_zik.android.utils.preferences
import app.n_zik.innertube.Innertube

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
    refreshInstalledHomeWidgets(context, manager, playbackUpdate = playbackUpdate, timingUpdates = timingUpdates, ready = true)
    Unit
}

private suspend fun refreshInstalledHomeWidgets(
    context: Context,
    manager: AppWidgetManager,
    requested: HomeWidget? = null,
    playbackUpdate: Boolean = false,
    timingUpdates: MutableList<WidgetTimingUpdate>? = null,
    ready: Boolean = context.isLibraryReady(),
): Boolean {
    val profile = getActiveProfile(context)
    val scope = context.homeWidgetScope()
    val revision = widgetContentRevision
    fun current() = profile == getActiveProfile(context) && scope == context.homeWidgetScope()
    fun accessCurrent() = revision == widgetContentRevision && current()

    // A previous load may still own either mutex when the account changes.
    val pending = HomeWidget.entries.filter { widget ->
        widget.redactIfStale(context, manager, profile, scope, ::current) || requested == null || requested == widget
    }
    if (!ready) return false
    var published = false
    for (widget in pending) {
        if (!current()) return false
        val valid = if (widget == HomeWidget.ACCESS) ::accessCurrent else ::current
        if (widget.publish(context, manager, playbackUpdate, timingUpdates, profile, scope, valid)) published = true
    }
    if (published && !playbackUpdate) requestPlayerUpdate(context)
    return true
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

internal data class HomeWidgetArtworkKey(val profile: String, val heart: Int, val accent: Int, val scope: HomeWidgetScope, val revision: Long = 0L)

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

private enum class HomeWidget(private val receiver: Class<out HomeWidgetReceiver>) {
    ACCESS(QuickAccessWidgetReceiver::class.java),
    PICKS(QuickPicksWidgetReceiver::class.java);

    private val mutex = Mutex()
    @Volatile private var shelf: HomeWidgetShelf? = null

    fun installed(context: Context, manager: AppWidgetManager): IntArray =
        manager.getAppWidgetIds(ComponentName(context, receiver))

    suspend fun redactIfStale(
        context: Context,
        manager: AppWidgetManager,
        profile: String,
        scope: HomeWidgetScope,
        current: () -> Boolean,
    ): Boolean {
        val key = shelf?.key
        if (key?.profile == profile && key.scope == scope) return false
        val ids = installed(context, manager)
        if (!current() || ids.isEmpty()) return false
        shelf = null
        try {
            val player = PlaylistWidgetManager.currentPlayer(context, profile)
            val palette = widgetArtworkPalette(context, player.artworkColors)
            ids.forEach { id ->
                manager.publishPlaybackWidget(id, manager.getAppWidgetOptions(id), null, { shelf == null && current() }) { options ->
                    homeWidgetViews(context, options, palette, emptyList(), this == PICKS, player)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("HomeWidget").w("Cannot clear %s (%s)", name, error.javaClass.simpleName)
        }
        return true
    }

    suspend fun publish(
        context: Context,
        manager: AppWidgetManager,
        playbackUpdate: Boolean,
        timingUpdates: MutableList<WidgetTimingUpdate>?,
        profile: String,
        scope: HomeWidgetScope,
        current: () -> Boolean,
    ): Boolean = mutex.withLock {
        if (!current()) return@withLock false
        val ids = installed(context, manager)
        if (ids.isEmpty()) {
            shelf = null
            return@withLock false
        }
        try {
            val player = PlaylistWidgetManager.currentPlayer(context, profile)
            val palette = widgetArtworkPalette(context, player.artworkColors)
            val key = HomeWidgetArtworkKey(
                profile, context.widgetLikedIcon(), palette.accent.toArgb(), scope,
                if (this == ACCESS) widgetContentRevision else 0L,
            )
            val content = shelf?.reuseFor(playbackUpdate, key) ?: run {
                val songs = if (this == PICKS) QuickPicksRepository.widgetSongs(context).take(MAX_WIDGET_SONGS) else null
                val selection = if (this == ACCESS) widgetShortcutSnapshot(context, recommendationsOnly = false) else null
                val shortcuts = songs?.map { HomeShortcut("quickPick", it.id, it.title, it.thumbnailUrl) }
                    ?: requireNotNull(selection).items.take(QUICK_ACCESS_SIZE)
                if (!current()) return@withLock false
                val cards = widgetCards(context, profile, shortcuts, key.accent)
                if (cards.size != shortcuts.size) return@withLock false
                HomeWidgetShelf(
                    key, shortcuts, prepareHomeWidgetItems(context, cards, songs?.map { it.cleanArtistsText() }),
                    selection?.timestamp,
                )
            }
            if (!current()) return@withLock false
            val badges = widgetBadges(context, content.shortcuts)
            val decorated = withContext(NzikDispatchers.MEDIA) {
                content.items.mapIndexed { index, item ->
                    val badge = badges[index]
                    if (badge.empty) item else {
                        val copy = item.artwork.copy(Bitmap.Config.ARGB_8888, true) ?: return@mapIndexed item
                        badge.draw(context, copy, palette)
                        item.copy(artwork = copy)
                    }
                }
            }
            if (!current()) return@withLock false
            shelf = content
            ids.forEach { id ->
                manager.publishPlaybackWidget(
                    id, manager.getAppWidgetOptions(id), timingUpdates,
                    stillCurrent = { shelf === content && current() },
                ) { options ->
                    homeWidgetViews(context, options, palette, decorated, this == PICKS, player)
                }
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: LibraryStartupException) {
            Timber.tag("HomeWidget").w("Library unavailable, deferring widget refresh")
            PlaylistWidgetRefreshWorker.schedule(context)
            false
        } catch (error: Exception) {
            Timber.tag("HomeWidget").w("Could not update %s (%s)", name, error.javaClass.simpleName)
            false
        }
    }
}
