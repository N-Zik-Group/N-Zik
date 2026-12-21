package app.n_zik.android.playback.services.lifecycle

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.preferences

@UnstableApi
internal class PlaybackServiceSettingsRestart(
    private val service: PlayerServiceModern,
) {
    var stoppingForSettingsRestart = false
        private set
    private var stoppedStreamingCleanup: ((ActiveStreamingCleanup.BoundCache?) -> Unit)? = null

    fun takeCleanup(): ((ActiveStreamingCleanup.BoundCache?) -> Unit)? {
        val cleanup = stoppedStreamingCleanup
        stoppedStreamingCleanup = null
        return cleanup
    }

    /**
     * This method should ONLY be called when the application (sc. activity) is in the foreground!
     */
    internal val canRestartFromSettings: Boolean
        get() = service.session.hasSession &&
            service.session.mediaSession.connectedControllers.none { service.session.mediaSession.isAutoCompanionController(it) }

    internal suspend fun awaitDestruction() = service.playbackLifecycle.destructionCompleted.await()

    internal suspend fun awaitDestructionStarted() = service.playbackLifecycle.destructionStarted.await()

    internal fun captureSettingsRestartPlayback(): SettingsRestartPlayback? =
        SettingsRestartPlayback.capture(service.player)

    internal suspend fun restoreSettingsRestartPlayback(playback: SettingsRestartPlayback) {
        service.playbackLifecycle.playbackReady.await()
        val replacement = service.player
        playback.restore(replacement, service.preferences.getBoolean(parentalControlEnabledKey, false)) {
            replacement.setShuffleOrder(DefaultShuffleOrder(it, System.currentTimeMillis()))
        }
    }

    internal fun stopForSettingsRestart(cleanup: ((ActiveStreamingCleanup.BoundCache?) -> Unit)?) {
        // Media3 can issue a new foreground-service start when the old playback pauses.
        stoppingForSettingsRestart = true
        stoppedStreamingCleanup = cleanup
        val guestPauseListener = service.players.guestGuardPlayer.onGuestPlayPause
        service.players.guestGuardPlayer.onGuestPlayPause = null
        try {
            service.pauseAllPlayersAndStopSelf()
        } finally {
            service.players.guestGuardPlayer.onGuestPlayPause = guestPauseListener
        }
    }

    internal fun cancelSettingsRestartStop() {
        stoppedStreamingCleanup = null
        stoppingForSettingsRestart = false
        if (!service.playbackLifecycle.isDestroying) service.notifications.updateDefaultNotification()
    }
}
