package app.n_zik.android.playback.services.transport

import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Crossfade and the Listen Together host already own the track transition. */
internal fun trackBoundaryPauseMs(configuredMs: Long, crossfadeEnabled: Boolean, guestLocked: Boolean): Long =
    if (crossfadeEnabled || guestLocked) 0 else configuredMs

/** Keeps the pending resume with the playback service, across UI and screen changes. */
@UnstableApi
internal class TrackBoundaryPause(private val scope: CoroutineScope) {
    private var pendingResume: Job? = null

    fun refresh(owner: ExoPlayer, isSleepTimerArmed: () -> Boolean, pauseMs: () -> Long) {
        val next = nextTrackIndex(owner)
        owner.pauseAtEndOfMediaItems = isSleepTimerArmed() ||
            (pauseMs() > 0 && next in 0 until owner.mediaItemCount)
    }

    fun scheduleResume(owner: ExoPlayer, pauseMs: () -> Long, canResume: () -> Boolean) {
        val boundary = boundary(owner) ?: return
        schedule(pauseMs()) {
            if (canResume() && !owner.playWhenReady && owner.playbackState == Player.STATE_READY &&
                owner.playerError == null && boundary(owner) == boundary
            ) {
                owner.play()
            }
        }
    }

    fun schedule(delayMs: Long, resume: () -> Unit) {
        cancel()
        pendingResume = scope.launch {
            delay(delayMs)
            pendingResume = null
            resume()
        }
    }

    fun cancel() {
        pendingResume?.cancel()
        pendingResume = null
    }

    private fun boundary(owner: Player): Pair<Any, Any>? {
        val timeline = owner.currentTimeline
        val current = owner.currentMediaItemIndex
        val next = nextTrackIndex(owner)
        if (current !in 0 until timeline.windowCount || next !in 0 until timeline.windowCount) return null
        val window = Timeline.Window()
        val currentUid = timeline.getWindow(current, window).uid
        return currentUid to timeline.getWindow(next, window).uid
    }

    private fun nextTrackIndex(owner: Player): Int =
        if (owner.repeatMode == Player.REPEAT_MODE_ONE) owner.currentMediaItemIndex else owner.nextMediaItemIndex
}
