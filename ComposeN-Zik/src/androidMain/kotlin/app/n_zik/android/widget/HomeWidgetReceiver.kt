package app.n_zik.android.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.components.ui.screens.home.quickpicks.HomeShortcut
import app.n_zik.android.components.ui.screens.home.quickpicks.QUICK_ACCESS_SIZE
import app.n_zik.android.components.ui.screens.home.quickpicks.widgetShortcuts
import app.n_zik.android.core.backup.LibraryStartupException
import app.n_zik.android.core.backup.isLibraryReady
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.repository.QuickPicksRepository
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getActiveProfile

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
                if (!app.isLibraryReady() || withTimeoutOrNull(8000) { kind.publish(app, appWidgetManager) } == null) {
                    PlaylistWidgetRefreshWorker.schedule(app)
                } else requestPlayerUpdate(app)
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

/** Repopulates all Home-backed widgets after a profile or shortcut change. */
internal fun refreshHomeWidgets(context: Context) {
    val app = context.applicationContext
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        val manager = AppWidgetManager.getInstance(app)
        val playlists = manager.getAppWidgetIds(ComponentName(app, PlaylistWidgetReceiver::class.java))
        if (!app.isLibraryReady()) {
            if (playlists.isNotEmpty() || HomeWidget.entries.any { it.installed(app, manager).isNotEmpty() }) {
                PlaylistWidgetRefreshWorker.schedule(app)
            }
            return@launch
        }
        publishHomeWidgets(app, manager)
        PlaylistWidgetManager.refreshIdleWidgets(app, manager, playlists)
    }
}

/** Updates song rows when a new recommendation snapshot becomes available. */
internal fun refreshQuickPicksWidget(context: Context) {
    val app = context.applicationContext
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        val manager = AppWidgetManager.getInstance(app)
        if (app.isLibraryReady()) {
            if (HomeWidget.PICKS.publish(app, manager)) requestPlayerUpdate(app)
        } else if (HomeWidget.PICKS.installed(app, manager).isNotEmpty()) PlaylistWidgetRefreshWorker.schedule(app)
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
    var published = false
    HomeWidget.entries.forEach {
        if (it.publish(context, manager, playbackUpdate, timingUpdates)) published = true
    }
    if (published && !playbackUpdate) requestPlayerUpdate(context)
}

internal data class HomeWidgetArtworkKey(val profile: String, val heart: Int, val accent: Int)

internal data class HomeWidgetShelf(
    val key: HomeWidgetArtworkKey,
    val shortcuts: List<HomeShortcut>,
    val items: List<HomeWidgetItem>,
) {
    fun reuseFor(playbackUpdate: Boolean, requested: HomeWidgetArtworkKey): HomeWidgetShelf? =
        takeIf { playbackUpdate && key == requested }
}

private enum class HomeWidget(private val receiver: Class<out HomeWidgetReceiver>) {
    ACCESS(QuickAccessWidgetReceiver::class.java),
    PICKS(QuickPicksWidgetReceiver::class.java);

    private val mutex = Mutex()
    @Volatile private var shelf: HomeWidgetShelf? = null

    fun installed(context: Context, manager: AppWidgetManager): IntArray =
        manager.getAppWidgetIds(ComponentName(context, receiver))

    suspend fun publish(
        context: Context,
        manager: AppWidgetManager,
        playbackUpdate: Boolean = false,
        timingUpdates: MutableList<WidgetTimingUpdate>? = null,
    ): Boolean = mutex.withLock {
        val ids = installed(context, manager)
        if (ids.isEmpty()) {
            shelf = null
            return@withLock false
        }
        val profile = getActiveProfile(context)
        try {
            val player = PlaylistWidgetManager.currentPlayer(context, profile)
            val palette = widgetArtworkPalette(context, player.artworkColors)
            val key = HomeWidgetArtworkKey(profile, context.widgetLikedIcon(), palette.accent.toArgb())
            val content = shelf?.reuseFor(playbackUpdate, key) ?: run {
                val songs = if (this == PICKS) QuickPicksRepository.widgetSongs(context).take(MAX_WIDGET_SONGS) else null
                val shortcuts = songs?.map { HomeShortcut("quickPick", it.id, it.title, it.thumbnailUrl) }
                    ?: widgetShortcuts(context, recommendationsOnly = false).take(QUICK_ACCESS_SIZE)
                if (profile != getActiveProfile(context)) return@withLock false
                val cards = widgetCards(context, profile, shortcuts, key.accent)
                if (cards.size != shortcuts.size) return@withLock false
                HomeWidgetShelf(key, shortcuts, prepareHomeWidgetItems(context, cards, songs?.map { it.cleanArtistsText() }))
            }
            if (profile != getActiveProfile(context)) return@withLock false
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
            if (profile != getActiveProfile(context)) return@withLock false
            shelf = content
            ids.forEach { id ->
                manager.publishPlaybackWidget(
                    id, manager.getAppWidgetOptions(id), timingUpdates,
                    stillCurrent = { shelf === content && profile == getActiveProfile(context) },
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
