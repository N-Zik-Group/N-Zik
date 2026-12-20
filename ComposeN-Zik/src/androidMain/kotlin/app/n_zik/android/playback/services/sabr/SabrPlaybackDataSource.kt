package app.n_zik.android.playback.services.sabr

import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.TreeMap
import java.util.concurrent.atomic.AtomicReference

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrChunk
import com.metrolist.innertubex.sabr.SabrFailureKind
import com.metrolist.innertubex.sabr.SabrProtocolException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import timber.log.Timber

import app.n_zik.android.playback.services.engine.isDnsFailure
import app.n_zik.android.playback.services.engine.isPlaybackCancellation
import app.n_zik.android.playback.services.streaming.PlaybackTransportSessionChangedException
import app.n_zik.android.utils.coroutines.NzikDispatchers

internal open class SabrBootstrapExpiredException(message: String = "SABR playback requires a new bootstrap") : IOException(message)

internal class SabrAttestationRejectedException(
    val refreshAttestation: (suspend () -> Unit)? = null,
) : SabrBootstrapExpiredException("SABR attestation was rejected")

/** Supplies Media3 with the container bytes carried by SABR for one playback occurrence. */
@UnstableApi
@OptIn(ExperimentalSabrApi::class)
internal class SabrPlaybackDataSource(
    contentLength: Long?,
    private val chunksAt: (initialPlayerTimeMs: Long) -> Flow<SabrChunk>,
    private val durationMs: Long,
    private val readTimeoutMs: Long = 15_000L,
    private val beginCapture: () -> SabrDurableCapture? = { null },
    private val onCaptureComplete: (VerifiedSabrAudio, () -> Unit) -> Unit = { _, _ -> },
    private val video: Boolean = false,
    private val seekTimeMs: (position: Long) -> Long? = { null },
) : BaseDataSource(true) {
    private val contentLength = contentLength?.takeIf { it > 0L }
    private val seekTimes = TreeMap<Long, Long>()
    private val lifecycleLock = Any()

    @Volatile
    private var active: ReadSession? = null
    private var transferOpen = false

    override fun open(dataSpec: DataSpec): Long {
        val available = contentLength?.minus(dataSpec.position)
        if (available != null && available < 0L) throw outOfRange()
        val length = when {
            available == null -> dataSpec.length
            dataSpec.length == C.LENGTH_UNSET.toLong() -> available
            else -> minOf(available, dataSpec.length)
        }
        val session = synchronized(lifecycleLock) {
            check(active == null) { "SABR data source must be closed before opening" }
            transferInitializing(dataSpec)
            ReadSession(dataSpec, length).also { active = it }
        }
        try {
            if (length != 0L) session.fill()
            synchronized(lifecycleLock) {
                if (active !== session) throw cancelledRead()
                transferOpen = true
                transferStarted(dataSpec)
            }
        } catch (error: IOException) {
            synchronized(lifecycleLock) {
                if (active === session) close()
            }
            throw error
        }
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val session = active ?: throw cancelledRead()
        val count = session.read(buffer, offset, length)
        synchronized(lifecycleLock) {
            if (active !== session) throw cancelledRead()
            if (count > 0) bytesTransferred(count)
        }
        return count
    }

    override fun getUri(): Uri? = active?.request?.uri

    override fun close() {
        synchronized(lifecycleLock) {
            active?.cancel()
            active = null
            if (transferOpen) {
                transferOpen = false
                transferEnded()
            }
        }
    }

    private inner class ReadSession(val request: DataSpec, private var remaining: Long) {
        private val scope = CoroutineScope(NzikDispatchers.DATA + CoroutineName("SabrPlayback"))
        private val capture = AtomicReference(
            if (request.position == 0L && request.length == C.LENGTH_UNSET.toLong()) {
                try {
                    beginCapture()
                } catch (_: IOException) {
                    Timber.tag("SabrPlayback").d("SABR playback has no writable stage")
                    null
                }
            } else null,
        )
        private var position = request.position
        private var frontier = 0L
        private var lastChunk: SabrChunk? = null
        private var sawMedia = false
        private var latestEndTime = 0L
        private var ended = false
        private val initialTimes = sequence {
            if (request.position > 0L) {
                seekTimeMs(request.position)?.let { yield(it) }
                synchronized(seekTimes) { seekTimes.floorEntry(request.position)?.value }?.let { yield(it) }
            }
            yield(0L)
        }.map { (it - SEEK_PREROLL_MS).coerceAtLeast(0L) }.distinct().iterator()
        private var initialTime = initialTimes.next()
        @Volatile
        private var producer: Producer? = null

        fun cancel() {
            producer?.chunks?.cancel()
            scope.cancel()
            discardCapture()
        }

        private fun discardCapture() {
            try {
                capture.getAndSet(null)?.close()
            } catch (_: IOException) {
                Timber.tag("SabrPlayback").d("SABR playback could not close its stage")
            }
        }

        fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (remaining == 0L || ended) return C.RESULT_END_OF_INPUT
            fill()
            if (ended) return C.RESULT_END_OF_INPUT
            val chunk = checkNotNull(lastChunk)
            val bytesAvailable = frontier - position
            val limit = if (remaining == C.LENGTH_UNSET.toLong()) bytesAvailable else minOf(remaining, bytesAvailable)
            val count = minOf(length.toLong(), limit).toInt()
            val start = (position - chunk.startRange).toInt()
            chunk.data.copyInto(buffer, offset, start, start + count)
            position += count
            if (remaining != C.LENGTH_UNSET.toLong()) remaining -= count
            if (remaining == 0L && capture.get() != null) {
                try {
                    fill(minOf(readTimeoutMs, CAPTURE_END_TIMEOUT_MS))
                } catch (_: IOException) {
                    discardCapture()
                    Timber.tag("SabrPlayback").d("SABR capture could not confirm producer completion")
                }
            }
            return count
        }

        fun fill(timeoutMs: Long = readTimeoutMs) {
            if (position < frontier || ended) return
            try {
                // Media3's loader requires synchronous open/read. The producer uses the data dispatcher.
                runBlocking { withTimeout(timeoutMs) { receiveThroughPosition() } }
            } catch (_: TimeoutCancellationException) {
                cancel()
                throw timedOut()
            } catch (_: CancellationException) {
                throw cancelledRead()
            } catch (_: InterruptedException) {
                cancel()
                Thread.currentThread().interrupt()
                throw InterruptedIOException("SABR playback was interrupted").apply { initCause(InterruptedException()) }
            } catch (error: IOException) {
                cancel()
                throw error
            }
        }

        private suspend fun receiveThroughPosition() {
            while (position >= frontier && !ended) {
                val current = producer ?: Producer(initialTime).also { producer = it }
                val result = current.chunks.receiveCatching()
                val chunk = result.getOrNull()
                if (chunk == null) {
                    result.exceptionOrNull()?.let { throw it }
                    if (tryEarlierSeek()) continue
                    finish()
                    continue
                }
                validateRange(chunk)
                if (chunk.data.isEmpty()) continue
                if (initialTime > 0L && !sawMedia) {
                    if (chunk.isInitialization) continue
                    if (chunk.startRange > position && tryEarlierSeek()) continue
                    frontier = chunk.startRange
                }
                if (chunk.startRange > frontier && tryEarlierSeek()) continue
                accept(chunk)
            }
        }

        private fun tryEarlierSeek(): Boolean {
            if (!initialTimes.hasNext() || position != request.position) return false
            producer?.chunks?.cancel()
            producer?.job?.cancel()
            producer = null
            initialTime = initialTimes.next()
            frontier = 0L
            lastChunk = null
            sawMedia = false
            latestEndTime = 0L
            return true
        }

        private fun validateRange(chunk: SabrChunk) {
            val start = chunk.startRange
            val size = chunk.data.size
            val limit = if (video) MAX_VIDEO_CHUNK_BYTES else MAX_CHUNK_BYTES
            if (size > limit) throw IOException("SABR chunk size $size exceeds $limit bytes")
            if (start < 0L || start > Long.MAX_VALUE - size) throw IOException("Invalid SABR byte offset")
            if (contentLength != null && chunk.endRangeExclusive > contentLength) {
                throw IOException("SABR chunk exceeds the declared content length")
            }
        }

        private fun accept(chunk: SabrChunk) {
            if (chunk.startRange > frontier) throw IOException("SABR chunk skipped audio bytes")
            lastChunk?.let { previous ->
                val start = maxOf(previous.startRange, chunk.startRange)
                val end = minOf(frontier, chunk.endRangeExclusive)
                val previousOffset = (start - previous.startRange).toInt()
                val chunkOffset = (start - chunk.startRange).toInt()
                for (index in 0 until (end - start).coerceAtLeast(0).toInt()) {
                    if (previous.data[previousOffset + index] != chunk.data[chunkOffset + index]) {
                        throw IOException("SABR chunk changed overlapping audio bytes")
                    }
                }
            }
            // Replayed bytes can carry a later timestamp without advancing playback.
            if (chunk.endRangeExclusive > frontier && !chunk.isInitialization) {
                sawMedia = true
                val startMs = chunk.startMs
                if (startMs != null && startMs >= 0L) {
                    synchronized(seekTimes) {
                        seekTimes[chunk.startRange] = startMs
                        if (seekTimes.size > MAX_SEEK_POINTS) seekTimes.pollFirstEntry()
                    }
                    val lengthMs = chunk.durationMs ?: 0L
                    if (lengthMs > 0L && startMs <= Long.MAX_VALUE - lengthMs) {
                        latestEndTime = maxOf(latestEndTime, startMs + lengthMs)
                    }
                }
            }
            capture.get()?.let { collecting ->
                try {
                    collecting.append(chunk)
                } catch (_: IOException) {
                    discardCapture()
                    Timber.tag("SabrPlayback").d("SABR playback supplied incomplete capture metadata")
                }
            }
            if (chunk.endRangeExclusive > frontier) {
                frontier = chunk.endRangeExclusive
                lastChunk = chunk
            }
        }

        private fun finish() {
            if (position > frontier && contentLength == null) throw outOfRange()
            val endedEarly = latestEndTime > 0L && latestEndTime < durationMs.coerceAtLeast(0L) - END_TOLERANCE_MS
            if (!sawMedia || remaining > 0L || endedEarly) {
                throw EOFException("SABR stream ended before the requested audio was complete")
            }
            ended = true
            capture.getAndSet(null)?.let { completed ->
                runCatching {
                    completed.use {
                        completed.finish().use { audio ->
                            onCaptureComplete(audio) {
                                if (active !== this) throw cancelledRead()
                            }
                        }
                    }
                }.onFailure {
                    Timber.tag("SabrPlayback").d("SABR capture could not be published")
                }
            }
        }

        private inner class Producer(timeMs: Long) {
            val chunks = Channel<SabrChunk>(Channel.RENDEZVOUS)
            val job = scope.launch {
                try {
                    chunksAt(timeMs).collect { chunks.send(it) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Timber.tag("SabrPlayback").w("SABR producer failed (%s)", error.javaClass.simpleName)
                    chunks.close(producerFailure(error))
                }
            }.also { job -> job.invokeOnCompletion { error -> chunks.close(error) } }
        }
    }

    internal companion object {
        private const val CAPTURE_END_TIMEOUT_MS = 5_000L
        const val MAX_CHUNK_BYTES = 8 * 1024 * 1024
        // InnertubeX joins multiple UMP parts into one video segment before delivery.
        private const val MAX_VIDEO_CHUNK_BYTES = 16 * 1024 * 1024
        const val MAX_SEEK_POINTS = 256
        const val SEEK_PREROLL_MS = 1_000L
        const val END_TOLERANCE_MS = 3_000L

        fun cancelledRead(): InterruptedIOException =
            InterruptedIOException("SABR playback was closed").apply { initCause(CancellationException()) }

        fun timedOut(): DataSourceException = DataSourceException(
            "SABR playback timed out waiting for audio bytes",
            SocketTimeoutException(),
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        )

        // Request exceptions can contain signed endpoints. Preserve the recovery class without their messages.
        fun producerFailure(error: Exception): IOException {
            val causes = generateSequence<Throwable>(error) { it.cause }.take(16).toList()
            val protocol = causes.filterIsInstance<SabrProtocolException>().firstOrNull()
            return when {
                error is SabrBootstrapExpiredException || error is PlaybackTransportSessionChangedException -> error
                error.isPlaybackCancellation() -> cancelledRead()
                isDnsFailure(error) -> UnknownHostException("SABR audio DNS lookup failed")
                causes.any { it is SocketTimeoutException || it is HttpRequestTimeoutException } -> timedOut()
                causes.any { it is SocketException } -> DataSourceException(
                    "SABR audio connection failed",
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                )
                protocol?.kind == SabrFailureKind.ATTESTATION_REQUIRED -> SabrAttestationRejectedException()
                protocol?.kind == SabrFailureKind.RELOAD_PLAYER ||
                    protocol?.httpStatusCode in setOf(401, 403, 404, 410) -> SabrBootstrapExpiredException()
                else -> IOException("SABR audio request failed")
            }
        }

        fun outOfRange(): DataSourceException =
            DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
    }
}
