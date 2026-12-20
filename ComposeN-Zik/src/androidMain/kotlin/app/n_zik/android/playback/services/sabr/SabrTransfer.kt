package app.n_zik.android.playback.services.sabr

import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import com.metrolist.innertubex.sabr.SabrProtocolException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.selectUnbiased
import timber.log.Timber

import app.n_zik.android.playback.services.engine.isFatalCustomException
import app.n_zik.android.playback.services.engine.isPlaybackCancellation
import app.n_zik.android.playback.services.streaming.PlaybackTransportSessionChangedException

internal const val MAX_PROACTIVE_SABR_ATTEMPTS = 3
private const val MAX_RENEWAL_HISTORY_BYTES = 8 * 1024 * 1024
private const val MAX_RENEWAL_HISTORY_CHUNKS = 64

@OptIn(ExperimentalSabrApi::class)
internal class SabrStreamAttempt(
    val bootstrap: SabrBootstrap,
    val chunksAt: (Long) -> Flow<SabrChunk>,
    val isTokenless: () -> Boolean = { bootstrap.poToken?.isNotEmpty() != true },
)

// SDK 0.14.0 makes three attempts. Only restart a cold stream before it has delivered any bytes.
@OptIn(ExperimentalSabrApi::class)
internal fun Flow<SabrChunk>.retrySabrStartup(checkCurrent: () -> Unit): Flow<SabrChunk> = flow {
    var started = false
    emitAll(this@retrySabrStartup.onEach { started = true }.retryWhen { failure, attempt ->
        if (started || attempt != 0L || failure.isPlaybackCancellation() || failure.isFatalCustomException()) {
            return@retryWhen false
        }
        val transient = when (failure) {
            is SabrProtocolException -> failure.httpStatusCode in setOf(408, 425, 500, 502, 503, 504)
            is SocketException, is SocketTimeoutException, is HttpRequestTimeoutException -> true
            else -> false
        }
        if (!transient) return@retryWhen false
        checkCurrent()
        delay(1_000L)
        checkCurrent()
        true
    })
}

/** Stages a tokenless replacement while the original still supplies audio. */
@OptIn(ExperimentalSabrApi::class)
internal fun SabrStreamAttempt.chunksWithRenewal(
    initialTimeMs: Long,
    renew: suspend () -> SabrStreamAttempt?,
    renewalAfterMs: Long = 20_000L,
    renewalTimeoutMs: Long = 6_000L,
    checkCurrent: () -> Unit = {},
): Flow<SabrChunk> = flow {
    coroutineScope {
        var original = SabrProducer(this) {
            chunksAt(initialTimeMs).map { OriginalSabrChunk(it, isTokenless()) }
        }
        var candidate: SabrProducer<OriginalSabrChunk>? = null
        var deadline: Job? = null
        var preparation: SabrHandoff? = null
        var attempts = 0
        var nextRenewalMs = renewalAfterMs
        var originalFailure: Throwable? = null
        var initialization: SabrChunk? = null
        var frontier = 0L
        var latestEndMs = 0L
        var renewedAfter: SabrChunk? = null

        fun checkProgress(chunk: SabrChunk) {
            if (chunk.isInitialization || !chunk.hasValidRange() || chunk.endRangeExclusive <= frontier) return
            val end = chunk.mediaEndTimeMs() ?: return
            if (end <= latestEndMs) throw IOException("SABR audio timeline did not advance")
            latestEndMs = end
        }

        fun discardCandidate() {
            candidate?.cancel()
            candidate = null
            deadline?.cancel()
            preparation = null
        }

        fun stageRenewal(chunk: SabrChunk, tokenless: Boolean) {
            if (!tokenless || attempts >= MAX_PROACTIVE_SABR_ATTEMPTS ||
                !canRenew(chunk, initialTimeMs, nextRenewalMs)
            ) return
            val progress = checkNotNull(chunk.mediaEndTimeMs()) - initialTimeMs
            nextRenewalMs = progress + (5_000L shl attempts)
            attempts++
            val startMs = checkNotNull(chunk.startMs)
            val restart = (startMs - SabrPlaybackDataSource.SEEK_PREROLL_MS).coerceAtLeast(0L)
            val replacement = SabrProducer(this@coroutineScope) {
                checkCurrent()
                renew()?.takeIf { bootstrap.hasSameAudio(it.bootstrap) }?.let { attempt ->
                    attempt.chunksAt(restart).map { OriginalSabrChunk(it, attempt.isTokenless()) }
                }
            }
            preparation = SabrHandoff(chunk)
            candidate = replacement
            deadline = launch {
                delay(renewalTimeoutMs)
                replacement.expire()
            }
        }

        try {
            var reading = true
            while (reading || candidate != null) {
                selectUnbiased<Unit> {
                    val staged = candidate
                    val handoff = preparation
                    if (staged != null && handoff != null) {
                        staged.chunks.onReceiveCatching { result ->
                            checkCurrent()
                            val failure = result.exceptionOrNull()
                            if (failure != null && (failure is PlaybackTransportSessionChangedException || failure.isPlaybackCancellation())) {
                                throw failure
                            }
                            val incoming = result.getOrNull()
                            if (incoming == null) {
                                failure?.let { Timber.tag("SabrTransfer").d("Proactive stream failed (%s)", it.javaClass.simpleName) }
                                discardCandidate()
                            } else {
                                val extension = try {
                                    handoff.verify(incoming.chunk, initialization, bootstrap.contentLengthBytes)
                                } catch (failure: IOException) {
                                    Timber.tag("SabrTransfer").d("Proactive stream failed verification (%s)", failure.message)
                                    discardCandidate()
                                    null
                                }
                                if (extension != null && staged.commit()) {
                                    deadline?.cancel()
                                    preparation = null
                                    original.cancel()
                                    original = staged
                                    candidate = null
                                    originalFailure = null
                                    reading = true
                                    renewedAfter = extension
                                    nextRenewalMs = (extension.mediaEndTimeMs() ?: latestEndMs) - initialTimeMs + renewalAfterMs
                                    checkProgress(extension)
                                    frontier = extension.endRangeExclusive
                                    emit(extension)
                                }
                            }
                        }
                    }
                    if (reading) original.chunks.onReceiveCatching { result ->
                        checkCurrent()
                        result.exceptionOrNull()?.let { failure ->
                            if (!failure.canResumeSabr()) throw failure
                            originalFailure = failure
                        }
                        val originalChunk = result.getOrNull()
                        if (originalChunk == null) {
                            reading = false
                            if (frontier == bootstrap.contentLengthBytes) discardCandidate()
                        } else {
                            val chunk = originalChunk.chunk
                            val previous = renewedAfter
                            if (previous != null) {
                                if (chunk.data.isEmpty()) return@onReceiveCatching
                                chunk.requireValidRange(bootstrap.contentLengthBytes)
                                if (chunk.isInitialization) {
                                    chunk.verifyInitialization(initialization)
                                    return@onReceiveCatching
                                }
                                if (chunk.startRange != frontier) throw IOException("Renewed SABR returned discontinuous audio")
                                chunk.verifyMediaContinuity(previous)
                                renewedAfter = chunk
                            }
                            checkProgress(chunk)
                            emit(chunk)
                            if (chunk.isInitialization && chunk.data.isNotEmpty() && initialization == null) initialization = chunk
                            if (!chunk.isInitialization && chunk.hasValidRange() && chunk.endRangeExclusive > frontier) {
                                val previousFrontier = frontier
                                frontier = chunk.endRangeExclusive
                                if (handoff != null) {
                                    if (!handoff.remember(chunk, previousFrontier)) discardCandidate()
                                } else {
                                    stageRenewal(chunk, originalChunk.tokenless)
                                }
                            }
                        }
                    }
                }
            }

            originalFailure?.let { throw it }
        } finally {
            original.cancel()
            discardCandidate()
        }
    }
}

private fun Throwable.canResumeSabr(): Boolean =
    this is Exception && this !is PlaybackTransportSessionChangedException &&
        !isPlaybackCancellation() && !isFatalCustomException() &&
        (this is IOException || SabrPlaybackDataSource.producerFailure(this) is SabrBootstrapExpiredException)

/** Keeps a download stage open across one interrupted request, including after a proactive switch. */
@OptIn(ExperimentalSabrApi::class)
internal fun SabrStreamAttempt.downloadChunks(
    checkCurrent: () -> Unit,
    renew: suspend () -> SabrStreamAttempt?,
    initialTimeMs: Long = 0L,
    resume: suspend (Exception) -> SabrStreamAttempt?,
): Flow<SabrChunk> = flow {
    var initialization: SabrChunk? = null
    var lastMedia: SabrChunk? = null
    var interruption: Exception? = null
    chunksWithRenewal(initialTimeMs, renew, checkCurrent = checkCurrent)
        .catch { failure ->
            if (failure !is Exception || !failure.canResumeSabr()) throw failure
            interruption = failure
        }.collect { chunk ->
            emit(chunk)
            if (chunk.isInitialization) {
                if (initialization == null && chunk.data.isNotEmpty()) initialization = chunk
            } else if (chunk.hasValidRange() && chunk.endRangeExclusive > (lastMedia?.endRangeExclusive ?: 0L)) {
                lastMedia = chunk
            }
        }

    val anchor = lastMedia
    val incomplete = anchor != null && (bootstrap.contentLengthBytes?.let { anchor.endRangeExclusive < it }
        ?: ((anchor.mediaEndTimeMs() ?: 0L) < bootstrap.durationMs))
    if (!incomplete || anchor.startMs == null) {
        interruption?.let { throw it }
        return@flow
    }
    checkCurrent()
    val failure = interruption ?: EOFException("SABR download ended prematurely")
    val replacement = resume(failure) ?: throw failure
    checkCurrent()
    if (!bootstrap.hasSameAudio(replacement.bootstrap)) throw IOException("SABR download changed representation")
    val handoff = SabrHandoff(anchor)
    val restart = (checkNotNull(anchor.startMs) - SabrPlaybackDataSource.SEEK_PREROLL_MS).coerceAtLeast(0L)
    var resumed = false
    replacement.chunksAt(restart).collect { chunk ->
        checkCurrent()
        if (resumed) {
            emit(chunk)
        } else {
            handoff.verify(chunk, initialization, bootstrap.contentLengthBytes)?.let {
                emit(it)
                resumed = true
            }
        }
    }
    if (!resumed) throw EOFException("SABR download could not verify the resume boundary")
}

@OptIn(ExperimentalSabrApi::class)
private data class OriginalSabrChunk(val chunk: SabrChunk, val tokenless: Boolean)

private class SabrProducer<T>(scope: CoroutineScope, open: suspend () -> Flow<T>?) {
    val chunks = Channel<T>(Channel.RENDEZVOUS)
    private val preparing = AtomicBoolean(true)
    private val job = scope.launch {
        try {
            open()?.collect { chunks.send(it) }
        } catch (failure: Exception) {
            chunks.close(failure)
        }
    }.also { job -> job.invokeOnCompletion { failure -> chunks.close(failure) } }

    fun cancel() {
        chunks.cancel()
        job.cancel()
    }

    // The deadline and cutover can run on different threads.
    fun commit(): Boolean = preparing.compareAndSet(true, false)

    fun expire() {
        if (preparing.compareAndSet(true, false)) {
            chunks.close()
            job.cancel()
        }
    }
}

/** Holds only the original bytes that the candidate may need to verify. */
@OptIn(ExperimentalSabrApi::class)
private class SabrHandoff(anchor: SabrChunk) {
    private data class Range(val start: Long, val chunk: SabrChunk)

    private val history = mutableListOf(Range(anchor.startRange, anchor))
    private var retainedBytes = anchor.data.size
    private var verifiedThrough = anchor.startRange

    fun remember(chunk: SabrChunk, frontier: Long): Boolean {
        if (chunk.startRange > frontier || history.size == MAX_RENEWAL_HISTORY_CHUNKS ||
            chunk.data.size > MAX_RENEWAL_HISTORY_BYTES - retainedBytes
        ) return false
        history += Range(frontier, chunk)
        retainedBytes += chunk.data.size
        return true
    }

    fun verify(chunk: SabrChunk, initialization: SabrChunk?, contentLength: Long?): SabrChunk? {
        if (chunk.data.isEmpty()) return null
        chunk.requireValidRange(contentLength)
        if (chunk.isInitialization) {
            chunk.verifyInitialization(initialization)
            return null
        }
        if (chunk.startRange > verifiedThrough) throw IOException("Renewed SABR skipped the verification boundary")

        val previous = history.last().chunk
        val frontier = previous.endRangeExclusive
        for ((start, original) in history) {
            val overlapStart = maxOf(start, chunk.startRange)
            val overlapEnd = minOf(original.endRangeExclusive, chunk.endRangeExclusive)
            if (overlapStart >= overlapEnd) continue
            val originalOffset = (overlapStart - original.startRange).toInt()
            val candidateOffset = (overlapStart - chunk.startRange).toInt()
            for (index in 0 until (overlapEnd - overlapStart).toInt()) {
                if (original.data[originalOffset + index] != chunk.data[candidateOffset + index]) {
                    throw IOException("Renewed SABR changed the audio boundary")
                }
            }
        }
        verifiedThrough = maxOf(verifiedThrough, minOf(frontier, chunk.endRangeExclusive))
        if (verifiedThrough < frontier || chunk.endRangeExclusive <= frontier) return null
        if (chunk.startRange < history.first().start) {
            throw IOException("Renewed SABR extended from outside the verification window")
        }
        chunk.verifyMediaContinuity(previous)

        // The original already emitted the verified prefix.
        val overlap = (frontier - chunk.startRange).toInt()
        return if (overlap == 0) chunk else chunk.copy(
            data = chunk.data.copyOfRange(overlap, chunk.data.size),
            startRange = frontier,
        )
    }
}

@OptIn(ExperimentalSabrApi::class)
private fun SabrChunk.hasValidRange(): Boolean =
    data.isNotEmpty() && data.size <= SabrPlaybackDataSource.MAX_CHUNK_BYTES &&
        startRange >= 0L && startRange <= Long.MAX_VALUE - data.size

@OptIn(ExperimentalSabrApi::class)
private fun SabrChunk.requireValidRange(contentLength: Long?) {
    if (!hasValidRange() || contentLength?.let { endRangeExclusive > it } == true) {
        throw IOException("Renewed SABR returned an invalid range")
    }
}

@OptIn(ExperimentalSabrApi::class)
private fun SabrChunk.verifyInitialization(original: SabrChunk?) {
    if (original != null && (original.startRange != startRange || !original.data.contentEquals(data))) {
        throw IOException("Renewed SABR changed the audio initialization data")
    }
}

@OptIn(ExperimentalSabrApi::class)
private fun SabrChunk.verifyMediaContinuity(previous: SabrChunk) {
    val previousEndMs = previous.mediaEndTimeMs()
    val endMs = mediaEndTimeMs()
    if (previousEndMs != null && endMs != null && endMs <= previousEndMs) {
        throw IOException("Renewed SABR audio timeline did not advance")
    }
    val previousSequence = previous.sequenceNumber ?: return
    val time = startMs
    if (sequenceNumber?.toLong() != previousSequence.toLong() + 1L ||
        time == null || endMs == null || previousEndMs == null ||
        time - previousEndMs > SabrPlaybackDataSource.END_TOLERANCE_MS
    ) throw IOException("Renewed SABR has discontinuous media metadata")
}

@OptIn(ExperimentalSabrApi::class)
private fun SabrChunk.mediaEndTimeMs(): Long? {
    val time = startMs ?: return null
    val duration = durationMs ?: return null
    if (time < 0L || duration <= 0L || time > Long.MAX_VALUE - duration) return null
    return time + duration
}

@OptIn(ExperimentalSabrApi::class)
private fun SabrStreamAttempt.canRenew(chunk: SabrChunk, initialTimeMs: Long, renewalAfterMs: Long): Boolean {
    val end = chunk.mediaEndTimeMs() ?: return false
    return end - initialTimeMs >= renewalAfterMs &&
        bootstrap.contentLengthBytes?.let { chunk.endRangeExclusive < it } != false &&
        bootstrap.durationMs - end > SabrPlaybackDataSource.END_TOLERANCE_MS
}

@OptIn(ExperimentalSabrApi::class)
private fun SabrBootstrap.hasSameAudio(other: SabrBootstrap): Boolean =
    videoId == other.videoId &&
        audioFormat.lastModified > 0L && audioFormat == other.audioFormat &&
        audioTrackId == other.audioTrackId && isDrc == other.isDrc &&
        mimeType == other.mimeType && durationMs == other.durationMs &&
        (contentLengthBytes == null || other.contentLengthBytes == null || contentLengthBytes == other.contentLengthBytes)
