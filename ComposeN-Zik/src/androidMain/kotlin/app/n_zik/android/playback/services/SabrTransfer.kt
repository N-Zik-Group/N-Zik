package app.n_zik.android.playback.services

import java.io.IOException

import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

@OptIn(ExperimentalSabrApi::class)
internal class SabrStreamAttempt(
    val bootstrap: SabrBootstrap,
    val chunksAt: (Long) -> Flow<SabrChunk>,
    val isTokenless: () -> Boolean = { bootstrap.poToken?.isNotEmpty() != true },
)

/** Resolves a fresh tokenless transport while the original still supplies audio. */
@OptIn(ExperimentalSabrApi::class)
internal fun SabrStreamAttempt.chunksWithRenewal(
    initialTimeMs: Long,
    renew: suspend () -> SabrStreamAttempt?,
    renewalAfterMs: Long = 60_000L,
    renewalTimeoutMs: Long = 10_000L,
    checkCurrent: () -> Unit = {},
): Flow<SabrChunk> = flow {
    coroutineScope {
        var pendingRenewal: Deferred<SabrStreamAttempt?>? = null
        var replacement: SabrStreamAttempt? = null
        var boundary: SabrChunk? = null
        var initialization: SabrChunk? = null
        var frontier = 0L
        try {
            chunksAt(initialTimeMs).takeWhile { chunk ->
                checkCurrent()
                emit(chunk)
                if (chunk.isInitialization && chunk.data.isNotEmpty() && initialization == null) initialization = chunk
                val time = chunk.startMs
                val duration = chunk.durationMs ?: 0L
                if (!chunk.isInitialization && chunk.data.isNotEmpty() && chunk.endRangeExclusive > frontier) {
                    frontier = chunk.endRangeExclusive
                    val canSwitch = time != null && time >= 0L && duration > 0L && time <= Long.MAX_VALUE - duration &&
                        time + duration - initialTimeMs >= renewalAfterMs &&
                        bootstrap.contentLengthBytes?.let { frontier < it } != false &&
                        bootstrap.durationMs - (time + duration) > SabrPlaybackDataSource.END_TOLERANCE_MS
                    if (canSwitch) {
                        if (pendingRenewal == null && isTokenless()) {
                            pendingRenewal = async {
                                try {
                                    withTimeoutOrNull(renewalTimeoutMs) { renew() }?.takeIf { bootstrap.hasSameAudio(it.bootstrap) }
                                } catch (_: CancellationException) {
                                    currentCoroutineContext().ensureActive()
                                    null
                                } catch (failure: Exception) {
                                    Timber.tag("SabrTransfer").d("Proactive resolution failed (%s)", failure.javaClass.simpleName)
                                    null
                                }
                            }
                        }
                        val pending = pendingRenewal
                        if (pending?.isCompleted == true) {
                            replacement = pending.await()
                            if (replacement != null) boundary = chunk
                        }
                    }
                }
                replacement == null
            }.collect {}
        } finally {
            pendingRenewal?.cancel()
        }
        val renewed = replacement ?: return@coroutineScope
        val previous = checkNotNull(boundary)
        renewed.verifiedContinuation(previous, initialization, frontier).collect { chunk ->
            checkCurrent()
            emit(chunk)
        }
    }
}

/** Checks the overlapping bytes before exposing any new media from the renewed source. */
@OptIn(ExperimentalSabrApi::class)
private fun SabrStreamAttempt.verifiedContinuation(
    previous: SabrChunk,
    initialization: SabrChunk?,
    frontier: Long,
): Flow<SabrChunk> = flow {
    val restart = (checkNotNull(previous.startMs) - SabrPlaybackDataSource.SEEK_PREROLL_MS).coerceAtLeast(0L)
    var verifiedThrough = previous.startRange
    chunksAt(restart).collect { chunk ->
        if (chunk.data.isEmpty()) return@collect
        if (chunk.startRange < 0L || chunk.startRange > Long.MAX_VALUE - chunk.data.size) {
            throw IOException("Renewed SABR returned an invalid range")
        }
        if (chunk.isInitialization) {
            initialization?.let { original ->
                if (original.startRange != chunk.startRange || !original.data.contentEquals(chunk.data)) {
                    throw IOException("Renewed SABR changed the audio initialization data")
                }
            }
            return@collect
        }
        if (verifiedThrough < frontier) {
            if (chunk.startRange > verifiedThrough) throw IOException("Renewed SABR skipped the verification boundary")
            val start = maxOf(previous.startRange, chunk.startRange)
            val end = minOf(frontier, chunk.endRangeExclusive)
            for (position in start until end) {
                if (previous.data[(position - previous.startRange).toInt()] != chunk.data[(position - chunk.startRange).toInt()]) {
                    throw IOException("Renewed SABR changed the audio boundary")
                }
            }
            verifiedThrough = maxOf(verifiedThrough, end)
        }
        if (verifiedThrough == frontier && chunk.endRangeExclusive > frontier) emit(chunk)
    }
    if (verifiedThrough != frontier) throw IOException("Renewed SABR did not repeat the audio boundary")
}

@OptIn(ExperimentalSabrApi::class)
private fun SabrBootstrap.hasSameAudio(other: SabrBootstrap): Boolean =
    videoId == other.videoId &&
        audioFormat.lastModified > 0L && audioFormat == other.audioFormat &&
        audioTrackId == other.audioTrackId && isDrc == other.isDrc &&
        mimeType == other.mimeType && durationMs == other.durationMs &&
        (contentLengthBytes == null || other.contentLengthBytes == null || contentLengthBytes == other.contentLengthBytes)
