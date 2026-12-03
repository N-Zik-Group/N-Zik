package app.n_zik.android.playback.services

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import timber.log.Timber
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG

private const val AUTOMATIC_LOAD_MAX_FAILURES = 4
private const val AUTOMATIC_LOAD_MAX_MS = 25_000L

internal fun playbackLoadBudgetExhausted(failures: Int, elapsedMs: Long): Boolean =
    failures >= AUTOMATIC_LOAD_MAX_FAILURES || elapsedMs >= AUTOMATIC_LOAD_MAX_MS

@UnstableApi
internal class PlaybackLoadErrorPolicy(
    private val onRetryCount: (Int) -> Unit,
    private val onRetryExhausted: (IOException) -> Unit,
    private val isNetworkAvailable: () -> Boolean,
    private val isStaleMonitorOfflineFailure: (Throwable) -> Boolean,
) : DefaultLoadErrorHandlingPolicy() {
    private val firstFailureByTask = ConcurrentHashMap<Long, Long>()

    override fun onLoadTaskConcluded(loadTaskId: Long) {
        firstFailureByTask.remove(loadTaskId)
        super.onLoadTaskConcluded(loadTaskId)
    }

    // Let the service handle exhausted retries instead of asking Media3 for a nonexistent fallback.
    override fun isEligibleForFallback(exception: IOException) = false

    override fun getRetryDelayMsFor(
        loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo
    ): Long {
        // Invalidate cached stream URL on every retry so we fetch fresh URLs
        val mediaId = runCatching<String?> {
            loadErrorInfo.loadEventInfo.dataSpec.key
                ?: loadErrorInfo.loadEventInfo.dataSpec.uri.toString().substringAfter("watch?v=", "").takeIf { it.isNotEmpty() }
        }.getOrNull()
        if (mediaId != null) {
            streamUrlCache.invalidate(mediaId)
        }

        val count = loadErrorInfo.errorCount
        val event = loadErrorInfo.loadEventInfo
        val firstFailure = firstFailureByTask.putIfAbsent(event.loadTaskId, event.elapsedRealtimeMs)
            ?: event.elapsedRealtimeMs
        val retryElapsed = event.elapsedRealtimeMs - firstFailure
        val nextRetryDelay = count * 2_000L

        // Issue #881 (gh-881): the stall watchdog report includes this counter
        onRetryCount(count)

        // Use the same DNS result for the gate log.
        val dnsFailure = isDnsFailure(loadErrorInfo.exception)
        val staleMonitorOffline = isStaleMonitorOfflineFailure(loadErrorInfo.exception)

        val delayMs: Long
        if (loadErrorInfo.exception.isFatalCustomException()) {
            delayMs = C.TIME_UNSET
        } else if (isOfflineLoadFailure(loadErrorInfo.exception, isNetworkAvailable()) ||
            staleMonitorOffline
        ) {
            // Offline recovery is handled by the player error callback.
            Timber.tag(PLAYBACK_DIAG_TAG).w(
                "LOAD_GATE offline=%b dnsFailure=%b staleMonitorOffline=%b mediaId=%s -> giving up, deferring to the onPlayerError gate",
                !isNetworkAvailable(),
                dnsFailure,
                staleMonitorOffline,
                mediaId,
            )
            return C.TIME_UNSET
        } else if (isRangeNotSatisfiableError(loadErrorInfo.exception) || isExpiredUrlError(loadErrorInfo.exception) ||
            loadErrorInfo.exception is PlaybackRepresentationChangedException
        ) {
            // These failures need a fresh source under the service's per-item budget.
            delayMs = C.TIME_UNSET
        } else if (playbackLoadBudgetExhausted(count, retryElapsed + nextRetryDelay)) {
            onRetryExhausted(loadErrorInfo.exception)
            delayMs = C.TIME_UNSET
        } else {
            delayMs = nextRetryDelay
        }

        Timber.tag(PLAYBACK_DIAG_TAG).w(
            "LOAD_RETRY count=%d mediaId=%s exception=%s delayMs=%d",
            count,
            mediaId,
            diagnosticExceptionSummary(loadErrorInfo.exception),
            delayMs,
        )
        return delayMs
    }
}
