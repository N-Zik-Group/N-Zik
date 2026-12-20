package app.n_zik.android.playback.services.session

import java.util.IdentityHashMap

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.utils.coroutines.NzikDispatchers

@UnstableApi
internal class PlaybackRetiredSessionPlayer(
    private val service: PlayerServiceModern,
) {
    var pendingSessionPlayerRelease: ExoPlayer? = null
        private set
    private var sessionRebindRecoveryJob: Job? = null

    private var playbackPlayersReleased = false

    fun releasePlaybackPlayersOnDestroy() {
        if (playbackPlayersReleased) return
        // Detach the session before releasing either the current or retained raw service.player.
        if (service.session.hasSession && runCatching { service.session.mediaSession.release() }.isFailure) return
        playbackPlayersReleased = true
        service.players.currentSeekCoalescer?.detach()
        val owned = IdentityHashMap<ExoPlayer, Boolean>()
        if (service.players.currentPlayer != null) owned[service.player] = true
        pendingSessionPlayerRelease?.let { owned[it] = true }
        pendingSessionPlayerRelease = null
        owned.keys.forEach { target ->
            runCatching {
                target.removeListener(service)
                target.removeListener(service.recovery.playbackDiagnosticsListener)
                service.players.detachPlaybackObservers(target)
                target.stop()
            }.onFailure { Timber.tag("PlayerServiceModern").e(it, "Failed to stop service.player during destruction") }
            runCatching {
                if (service.players.hasGuestGuard && service.players.guestGuardPlayerTarget === target) {
                    service.players.guestGuardPlayer.release()
                } else {
                    target.release()
                }
            }.onFailure { Timber.tag("PlayerServiceModern").e(it, "Failed to release service.player during destruction") }
        }
    }

    /** Retry independently of preloading, which is blocked while the old session target is retained. */
    fun scheduleSessionRebindRecovery() {
        if (service.playbackLifecycle.isDestroying || sessionRebindRecoveryJob?.isActive == true) return
        val retained = pendingSessionPlayerRelease ?: return
        sessionRebindRecoveryJob = service.coroutineScope.launch(NzikDispatchers.UI) {
            try {
                for (backoffMs in listOf(250L, 500L, 1000L, 2000L, 4000L)) {
                    delay(backoffMs)
                    if (service.playbackLifecycle.isDestroying || pendingSessionPlayerRelease !== retained) return@launch
                    // Resolve the live target on every attempt; never reattach a superseded service.player.
                    val target = service.player
                    if (rebindMediaSessionPlayer(target)) {
                        service.preparation.scheduleCrossfade()
                        return@launch
                    }
                }
                Timber.tag("PlayerServiceModern").e("MediaSession recovery exhausted; retaining its service.player until destruction")
            } finally {
                sessionRebindRecoveryJob = null
            }
        }
    }

    /** Releases the retired service.player only after the session has moved away or has been released. */
    private fun releasePendingSessionPlayer(retainedPlayer: Player? = null) {
        val pending = pendingSessionPlayerRelease ?: return
        if (pending === retainedPlayer) {
            pendingSessionPlayerRelease = null
            return
        }
        pendingSessionPlayerRelease = null
        runCatching {
            pending.stop()
            service.players.detachPlaybackObservers(pending)
        }.onFailure {
            Timber.tag("PlayerServiceModern").e(it, "Failed to stop retired session service.player")
        }
        runCatching { pending.release() }.onFailure {
            Timber.tag("PlayerServiceModern").e(it, "Failed to release retired session service.player")
        }
    }

    fun retain(outgoing: ExoPlayer) {
        if (pendingSessionPlayerRelease == null) pendingSessionPlayerRelease = outgoing
    }

    fun rebindMediaSessionPlayer(target: Player): Boolean {
        val rebound = service.session.rebindMediaSessionPlayer(target)
        if (rebound) releasePendingSessionPlayer(target)
        return rebound
    }

    fun cancelRecovery() {
        sessionRebindRecoveryJob?.cancel()
        sessionRebindRecoveryJob = null
    }
}
