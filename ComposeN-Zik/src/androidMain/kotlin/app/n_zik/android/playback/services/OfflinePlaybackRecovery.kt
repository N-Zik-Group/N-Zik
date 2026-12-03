package app.n_zik.android.playback.services

import androidx.annotation.MainThread
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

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

/** Owns the recovery of the exact item occurrence that failed while waiting for the network. */
@MainThread
@UnstableApi
internal class OfflinePlaybackRecovery {
    private var pending: PlaybackRecoveryTarget? = null
    private var retriedWhileOnline = false

    fun park(owner: ExoPlayer, error: PlaybackException) {
        pending = if (owner.playWhenReady) PlaybackRecoveryTarget.capture(owner, error) else null
    }

    fun recover(currentPlayer: ExoPlayer) {
        val request = pending ?: return
        pending = null
        if (currentPlayer.playWhenReady) request.retry(currentPlayer)
    }

    fun recoverWhileAlreadyOnline(currentPlayer: ExoPlayer): Boolean {
        if (retriedWhileOnline || pending == null) return false
        retriedWhileOnline = true
        recover(currentPlayer)
        return true
    }

    fun resetOnlineRetry() {
        retriedWhileOnline = false
    }

    fun cancel() {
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
            owner.playerError !== error || currentWindowUid(owner) != windowUid
        ) return

        if (seekToStart) owner.seekTo(owner.currentMediaItemIndex, 0)
        // Preparing an idle player retains its live play intent and its position.
        owner.prepare()
    }

    companion object {
        fun capture(owner: ExoPlayer, error: PlaybackException): PlaybackRecoveryTarget? =
            currentWindowUid(owner)?.let { PlaybackRecoveryTarget(owner, it, error) }

        private fun currentWindowUid(player: ExoPlayer): Any? {
            val timeline = player.currentTimeline
            val index = player.currentMediaItemIndex
            return if (index in 0 until timeline.windowCount) timeline.getWindow(index, Timeline.Window()).uid else null
        }
    }
}
