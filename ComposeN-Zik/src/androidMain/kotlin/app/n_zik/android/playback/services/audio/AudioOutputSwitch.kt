package app.n_zik.android.playback.services.audio

import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock

/** Owns a temporary playback pause for the service that changes the preferred output. */
internal class AudioOutputSwitch(private val scope: CoroutineScope, private val player: () -> Player) {
    private var pendingResume: Job? = null
    private var pendingPlayer: Player? = null
    private var pendingTrack: Pair<Int, String>? = null

    fun cancelPendingResume() {
        pendingResume?.cancel()
        pendingResume = null
        pendingTrack = null
        pendingPlayer = null
    }

    fun apply(changeOutput: () -> Boolean): Boolean {
        val target = player()
        val track = target.currentMediaItem?.let { target.currentMediaItemIndex to it.mediaId }
        if (!changeOutput()) return false

        val ownsPause = pendingPlayer === target && pendingTrack == track
        val shouldResume = track != null && (target.playWhenReady || ownsPause)
        cancelPendingResume()
        if (shouldResume) {
            pendingPlayer = target
            pendingTrack = track
            if (target.playWhenReady) target.pause()
            pendingResume = scope.launch {
                delay(1_000)
                pendingTrack = null
                pendingResume = null
                pendingPlayer = null
                if (player() !== target || listenTogetherGuestLock.value) return@launch
                val currentTrack = target.currentMediaItem?.let { target.currentMediaItemIndex to it.mediaId }
                if (currentTrack == track && !target.playWhenReady) target.play()
            }
        }
        return true
    }
}
