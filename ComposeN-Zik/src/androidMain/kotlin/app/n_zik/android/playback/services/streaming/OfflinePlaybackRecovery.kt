package app.n_zik.android.playback.services.streaming

import androidx.annotation.MainThread
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.playback.services.engine.diagnosticExceptionSummary
import app.n_zik.android.playback.services.engine.isDnsFailure
import app.n_zik.android.playback.services.engine.isStreamResolutionOffline
import app.n_zik.android.playback.services.engine.shouldWaitForNetwork
import app.n_zik.android.design.helpers.toast.Toaster

private val ONLINE_RETRY_DELAYS_MS = longArrayOf(0L, 750L, 1_500L, 3_000L)

/** Source errors can arrive after Media3 publishes a seek to another window. */
@MainThread
@UnstableApi
internal fun matchesPlaybackErrorPeriod(player: Player, periodUid: Any?): Boolean {
    if (periodUid == null) return true
    val timeline = player.currentTimeline
    val periodIndex = timeline.getIndexOfPeriod(periodUid)
    return periodIndex != C.INDEX_UNSET &&
        timeline.getPeriod(periodIndex, Timeline.Period()).windowIndex == player.currentMediaItemIndex
}

@MainThread
@UnstableApi
internal fun Player.playbackWindowUid(): Any? {
    val timeline = currentTimeline
    val index = currentMediaItemIndex
    return if (index in 0 until timeline.windowCount) timeline.getWindow(index, Timeline.Window()).uid else null
}

/** Owns the recovery of the exact item occurrence that failed while waiting for the network. */
@MainThread
@UnstableApi
internal class OfflinePlaybackRecovery {
    private var pending: PlaybackRecoveryTarget? = null
    private var onlineAttempts = 0
    private var onlineRetry: Job? = null

    fun handleOfflineError(
        error: PlaybackException,
        currentPlayer: () -> ExoPlayer,
        networkAvailable: () -> Boolean,
        networkConnected: () -> Boolean,
        staleMonitorOffline: () -> Boolean,
        isGuest: () -> Boolean,
        mediaIsLocal: () -> Boolean,
        isDestroying: () -> Boolean,
        retryScope: () -> CoroutineScope,
    ): Boolean {
        val dnsFailure = isDnsFailure(error)
        val staleMonitor = staleMonitorOffline()
        if (!shouldWaitForNetwork(error, networkAvailable()) && !staleMonitor) return false

        Timber.tag("PlayerServiceModern").d(
            "Offline gate decision: networkAvailable=${networkAvailable()} " +
                "dnsFailure=$dnsFailure " +
                "staleMonitorOffline=$staleMonitor " +
                "connectionCode=${(error.cause?.cause as? PlaybackException)?.errorCode} " +
                "summary=${diagnosticExceptionSummary(error)} -> waiting for network"
        )
        if (!isGuest() && !mediaIsLocal()) {
            park(currentPlayer(), error)
            // A transient DNS error can occur without a new connectivity callback.
            if ((dnsFailure || isStreamResolutionOffline(error)) &&
                networkAvailable() && networkConnected() &&
                scheduleOnlineRetry(
                    scope = retryScope(),
                    currentPlayer = currentPlayer,
                    isOnline = {
                        !isDestroying() && !isGuest() && networkAvailable() && networkConnected()
                    },
                )
            ) {
                return true
            }
        }
        Toaster.noInternet()
        return true
    }

    fun park(owner: ExoPlayer, error: PlaybackException) {
        pending = if (owner.playWhenReady) PlaybackRecoveryTarget.capture(owner, error) else null
    }

    fun recover(currentPlayer: ExoPlayer) {
        onlineRetry?.cancel()
        onlineRetry = null
        val request = pending ?: return
        pending = null
        if (currentPlayer.playWhenReady) request.retry(currentPlayer)
    }

    fun scheduleOnlineRetry(
        scope: CoroutineScope,
        currentPlayer: () -> ExoPlayer,
        isOnline: () -> Boolean,
    ): Boolean {
        val request = pending ?: return false
        if (onlineRetry?.isActive == true) return true
        val delayMillis = ONLINE_RETRY_DELAYS_MS.getOrNull(onlineAttempts) ?: return false
        onlineRetry = scope.launch {
            delay(delayMillis)
            onlineRetry = null
            if (pending !== request || !isOnline()) return@launch
            onlineAttempts++
            recover(currentPlayer())
        }
        return true
    }

    fun resetOnlineRetry() {
        onlineAttempts = 0
    }

    fun cancel() {
        onlineRetry?.cancel()
        onlineRetry = null
        pending = null
    }
}

@MainThread
@UnstableApi
internal class PlaybackRecoveryTarget private constructor(
    private val owner: ExoPlayer,
    private val windowUid: Any,
    private val error: PlaybackException,
) {
    fun retry(currentPlayer: ExoPlayer, seekToStart: Boolean = false) {
        if (currentPlayer !== owner || owner.playbackState != Player.STATE_IDLE ||
            owner.playerError !== error || owner.playbackWindowUid() != windowUid
        ) return

        if (seekToStart) owner.seekTo(owner.currentMediaItemIndex, 0)
        // Preparing an idle player retains its live play intent and its position.
        owner.prepare()
    }

    companion object {
        fun capture(owner: ExoPlayer, error: PlaybackException): PlaybackRecoveryTarget? =
            owner.playbackWindowUid()?.let { PlaybackRecoveryTarget(owner, it, error) }
    }
}
