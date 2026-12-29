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

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.services.diagnostics.CrossfadeAudioDiagnosticsRegistry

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
            // Keep the 20-step cadence over the speed-adjusted duration.
            val updateIntervalMs = (durationMs / 20L).coerceAtLeast(1L)
            var firstStep = true
            var midpointMarked = false
            while (true) {
                if (!ownsPair()) return@launch
                // Buffering and pauses freeze both gains.
                timeline.setPlaying(nextPlayer.isPlaying, crossfadeClockMs())
                if (nextPlayer.cannotResumeFade()) return@launch
                if (!nextPlayer.isPlaying) {
                    delay(100L)
                    continue
                }
                val elapsedMs = timeline.elapsedMs(crossfadeClockMs())
                val progress = applyGains(nextPlayer, currentPlayer, startVolume, elapsedMs, durationMs)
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
            if (ownsPair()) {
                finishOwnedFade(completed, activePlayer, nextPlayer, startVolume, cleanup, onCompleted)
            }
        }
    }
}

@UnstableApi
private fun ExoPlayer.cannotResumeFade(): Boolean =
    playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE || playerError != null

@UnstableApi
private fun applyGains(
    nextPlayer: ExoPlayer,
    currentPlayer: ExoPlayer,
    startVolume: Float,
    elapsedMs: Long,
    durationMs: Long,
): Float {
    val progress = if (durationMs == 0L) 1f else {
        (elapsedMs.toDouble() / durationMs).coerceIn(0.0, 1.0).toFloat()
    }
    val fadeIn = 1f - (1f - progress) * (1f - progress)
    nextPlayer.volume = startVolume * fadeIn
    currentPlayer.volume = startVolume * (1f - fadeIn)
    return progress
}

@UnstableApi
private fun finishOwnedFade(
    completed: Boolean,
    activePlayer: () -> ExoPlayer,
    nextPlayer: ExoPlayer,
    startVolume: Float,
    cleanup: () -> Unit,
    onCompleted: () -> Unit,
) {
    try {
        if (!completed && activePlayer() === nextPlayer) nextPlayer.volume = startVolume
    } finally {
        cleanup()
    }
    if (completed) onCompleted()
}
