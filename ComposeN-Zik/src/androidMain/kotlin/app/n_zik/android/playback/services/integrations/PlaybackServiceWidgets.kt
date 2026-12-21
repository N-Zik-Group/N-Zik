package app.n_zik.android.playback.services.integrations

import android.graphics.Color
import androidx.annotation.MainThread
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.artwork.BitmapProvider
import app.n_zik.android.core.coroutines.NzikDispatchers

@UnstableApi
internal class PlaybackServiceWidgets(
    private val service: PlayerServiceModern,
) {
    lateinit var bitmapProvider: BitmapProvider

    private val widgetUpdates = PlaybackWidgetUpdates(
        context = service,
        coroutineScope = service.coroutineScope,
        player = { service.player },
        widgetPlayer = { service.binder.player },
        bitmapProvider = { bitmapProvider },
        isDestroying = { service.playbackLifecycle.isDestroying },
        requestRender = ::updateWidgets,
    )

    /** Re-render paused widgets without starting playback or waking a stopped service. */
    fun refreshArtworkWidgets(mediaId: String? = null) {
        service.coroutineScope.launch(NzikDispatchers.UI) {
            if (service.playbackLifecycle.isDestroying || !::bitmapProvider.isInitialized || !service.players.hasGuestGuard) return@launch
            if (mediaId != null && service.binder.player.currentMediaItem?.mediaId != mediaId) return@launch
            widgetUpdates.refreshArtworkWidgets()
        }
    }

    @MainThread
    fun updateWidgets() {
        if (service.playbackLifecycle.isDestroying || !service.players.hasGuestGuard) return
        widgetUpdates.updateWidgets()
    }

    fun initializeBitmapProvider() {
        runCatching {
            bitmapProvider = BitmapProvider(
                scope = service.coroutineScope,
                colorProvider = { isSystemInDarkMode ->
                    if (isSystemInDarkMode) Color.BLACK else Color.WHITE
                }
            )
        }.onFailure {
            Timber.tag("PlayerServiceModern").e("Failed init bitmap provider ${it.stackTraceToString()}")
        }
    }

    fun startUpdates() = widgetUpdates.startWidgetUpdates()

    fun stopUpdates() = widgetUpdates.stopWidgetUpdates()
}
