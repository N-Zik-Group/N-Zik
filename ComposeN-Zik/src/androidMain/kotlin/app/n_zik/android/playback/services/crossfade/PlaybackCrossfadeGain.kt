package app.n_zik.android.playback.services.crossfade

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.playback.services.diagnostics.CrossfadeAudioDiagnosticsRegistry
import app.n_zik.android.utils.coroutines.NzikDispatchers

@UnstableApi
internal fun launchCrossfadeGain(
    scope: CoroutineScope,
    nextPlayer: ExoPlayer,
    currentPlayer: ExoPlayer,
    startVolume: Float,
    durationMs: Long,
    timeline: CrossfadeTimeline,
    crossfadeClockMs: () -> Long,
    crossfadeAudioDiagnostics: CrossfadeAudioDiagnosticsRegistry,
    ownsPair: () -> Boolean,
    activePlayer: () -> ExoPlayer,
    cleanup: () -> Unit,
    onCompleted: () -> Unit,
): Job {
    return scope.launch(NzikDispatchers.UI) {
        var completed = false
        try {
            // Metrolist model: 20 fixed steps over the speed-corrected duration.
            val updateIntervalMs = (durationMs / 20L).coerceAtLeast(1L)
            var firstStep = true
            var midpointMarked = false
            while (true) {
                if (!ownsPair()) return@launch
                // The fade clock only advances while the incoming track actually plays audio;
                // a buffering or paused incoming track freezes the gains in place.
                timeline.setPlaying(nextPlayer.isPlaying, crossfadeClockMs())
                // End, error and explicit stop cannot resume this fade. Pause/buffering can.
                if (nextPlayer.playbackState == Player.STATE_ENDED ||
                    nextPlayer.playbackState == Player.STATE_IDLE || nextPlayer.playerError != null
                ) return@launch
                if (!nextPlayer.isPlaying) {
                    delay(100L)
                    continue
                }
                val elapsedMs = timeline.elapsedMs(crossfadeClockMs())
                val progress = if (durationMs == 0L) 1f else {
                    (elapsedMs.toDouble() / durationMs).coerceIn(0.0, 1.0).toFloat()
                }
                val fadeIn = 1f - (1f - progress) * (1f - progress)
                nextPlayer.volume = startVolume * fadeIn
                currentPlayer.volume = startVolume * (1f - fadeIn)
                if (firstStep) {
                    crossfadeAudioDiagnostics.markHandoff("FADE_FIRST_STEP", currentPlayer, nextPlayer)
                    firstStep = false
                }
                if (!midpointMarked && progress >= 0.5f) {
                    crossfadeAudioDiagnostics.markHandoff("FADE_MIDPOINT", currentPlayer, nextPlayer)
                    midpointMarked = true
                }
                if (elapsedMs >= durationMs) break
                // A delayed update catches up instead of extending all remaining steps.
                val remainingMs = durationMs - timeline.elapsedMs(crossfadeClockMs())
                if (remainingMs > 0L) delay(minOf(updateIntervalMs, remainingMs))
            }
            nextPlayer.volume = startVolume
            currentPlayer.volume = 0f
            crossfadeAudioDiagnostics.markHandoff("FADE_COMPLETE", currentPlayer, nextPlayer)
            completed = true
        } catch (e: CancellationException) {
            crossfadeAudioDiagnostics.markHandoff("FADE_CANCELLED", currentPlayer, nextPlayer)
            throw e
        } catch (e: Exception) {
            crossfadeAudioDiagnostics.markHandoff("FADE_ERROR", currentPlayer, nextPlayer)
            Timber.tag("PlayerServiceModern").e(e, "Error during crossfade")
        } finally {
            // Cancellation can finish after a new pair has started. Only its owner cleans up.
            if (ownsPair()) {
                try {
                    if (!completed && activePlayer() === nextPlayer) nextPlayer.volume = startVolume
                } finally {
                    cleanup()
                }
                if (completed) onCompleted()
            }
        }
    }
}
