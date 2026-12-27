package app.n_zik.android.playback.services.integrations

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.playback.services.metadata.COMMITTED_TRACK_IDENTITY_EXTRA
import app.n_zik.android.data.database.Database
import app.n_zik.android.playback.artwork.BitmapProvider
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.integration.widgets.NZikWidgetManager
import app.n_zik.android.integration.widgets.appearance.WidgetAppearance
import app.n_zik.android.integration.widgets.playback.WidgetPlaybackSnapshot
import app.n_zik.android.integration.widgets.playback.WidgetTimingUpdate

/** Owns widget jobs for one playback service lifecycle. */
@UnstableApi
internal class PlaybackWidgetUpdates(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    private val player: () -> Player,
    private val widgetPlayer: () -> Player,
    private val bitmapProvider: () -> BitmapProvider,
    private val isDestroying: () -> Boolean,
    private val requestRender: () -> Unit,
) {
    private var widgetUpdateJob: Job? = null
    private var widgetRenderJob: Job? = null
    private var widgetArtworkJob: Job? = null
    private var timingRender: TimingRender? = null

    private data class TimingRender(
        val mediaId: String,
        val profileId: String,
        val updates: List<WidgetTimingUpdate>,
    )

    fun startWidgetUpdates() {
        if (widgetUpdateJob?.isActive == true) return
        widgetUpdateJob = coroutineScope.launch(NzikDispatchers.UI) {
            while (isActive && player().isPlaying) {
                delay(1000)
                if (player().isPlaying && !isDestroying()) updateTiming()
            }
        }
    }

    fun stopWidgetUpdates() {
        widgetUpdateJob?.cancel()
        widgetUpdateJob = null
    }

    fun refreshArtworkWidgets() {
        widgetArtworkJob?.cancel()
        widgetArtworkJob = coroutineScope.launch(NzikDispatchers.DATA) artworkJob@{
            if (!WidgetAppearance.hasWidgets(context.applicationContext)) return@artworkJob
            withContext(NzikDispatchers.UI) {
                if (isDestroying()) return@withContext
                val widgetPlayer = widgetPlayer()
                val artwork = widgetPlayer.mediaMetadata.artworkUri ?: widgetPlayer.currentMediaItem?.mediaMetadata?.artworkUri
                bitmapProvider().load(artwork) { requestRender() }
            }
        }
    }

    @MainThread
    fun updateWidgets() {
        widgetRenderJob?.cancel()
        timingRender = null
        val widgetPlayer = widgetPlayer()
        val item = widgetPlayer.currentMediaItem
        if (item == null) {
            widgetRenderJob = coroutineScope.launch(NzikDispatchers.DATA) {
                NZikWidgetManager.updateIdleWidgets(context.applicationContext)
            }
            return
        }
        val currentMediaId = item.mediaId

        val app = context.applicationContext
        val profileId = getActiveProfile(app)
        val playback = widgetPlayer.snapshotTiming()
        val streamMetadata = widgetPlayer.mediaMetadata
        val metadata = item.mediaMetadata.takeIf {
            it.extras?.getBoolean(COMMITTED_TRACK_IDENTITY_EXTRA) == true
        } ?: streamMetadata
        val visibility = MediaVisibility.current
        val artworkUri = if (visibility.hidden) null else streamMetadata.artworkUri ?: item.mediaMetadata.artworkUri
        val currentBitmap = bitmapProvider().bitmap.takeIf { !visibility.hidden && bitmapProvider().lastUri == artworkUri }

        widgetRenderJob = coroutineScope.launch(NzikDispatchers.DATA) {
            if (getActiveProfile(app) != profileId || !WidgetAppearance.hasWidgets(app)) return@launch
            val songId = currentMediaId.substringAfterLast('/')
            val likeState = Database.songTable.likeState(songId).first()
            if (getActiveProfile(app) != profileId) return@launch
            if (visibility !== MediaVisibility.current) return@launch
            val updates = mutableListOf<WidgetTimingUpdate>()

            NZikWidgetManager.updateWidgets(
                context = app,
                title = metadata.title?.toString().orEmpty().let { if (item.isExplicit) "e:$it" else it },
                artist = metadata.artist?.toString().orEmpty(),
                artworkBitmap = currentBitmap,
                isPlaying = playback.isPlaying,
                likeState = likeState,
                artworkUri = artworkUri?.toString(),
                playback = playback,
                timingUpdates = updates,
            )
            withContext(NzikDispatchers.UI) {
                if (!isDestroying() && getActiveProfile(app) == profileId && updates.isNotEmpty()) {
                    timingRender = TimingRender(currentMediaId, profileId, updates)
                }
            }
        }
    }

    private fun updateTiming() {
        val render = timingRender ?: return
        if (widgetRenderJob?.isActive == true) return
        val widgetPlayer = widgetPlayer()
        if (render.mediaId != widgetPlayer.currentMediaItem?.mediaId) return
        val playback = widgetPlayer.snapshotTiming()
        if (!playback.isPlaying || playback.durationMs <= 0) return

        widgetRenderJob = coroutineScope.launch(NzikDispatchers.DATA) {
            val app = context.applicationContext
            if (getActiveProfile(app) != render.profileId) return@launch
            val manager = AppWidgetManager.getInstance(app)
            render.updates.forEach { it.publish(manager, app.packageName, playback) }
        }
    }

    private fun Player.snapshotTiming() = WidgetPlaybackSnapshot(
        durationMs = duration.coerceAtLeast(0),
        positionMs = currentPosition.coerceAtLeast(0),
        sampledAtElapsedRealtimeMs = SystemClock.elapsedRealtime(),
        isPlaying = isPlaying,
        speed = playbackParameters.speed,
    )
}
