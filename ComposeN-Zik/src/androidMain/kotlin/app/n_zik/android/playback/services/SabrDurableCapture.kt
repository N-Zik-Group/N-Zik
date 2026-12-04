package app.n_zik.android.playback.services

import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.security.MessageDigest

import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import timber.log.Timber

import app.n_zik.android.core.profiles.ReadOnlyProfileCache
import app.n_zik.android.models.Format

internal const val MAX_DURABLE_SABR_BYTES = 16 * 1024 * 1024
private const val END_TOLERANCE_MS = 3_000L

internal data class VerifiedSabrAudio(val bytes: ByteArray, val rendition: PlaybackRendition)

@OptIn(ExperimentalSabrApi::class)
internal class SabrDurableCapture private constructor(
    private val format: Format,
    private val quality: String,
    private val durationMs: Long,
    private val bytes: ByteArray,
) {
    private var frontier = 0
    private var initialized = false
    private var lastSequence: Int? = null
    private var endTimeMs = 0L

    fun append(chunk: SabrChunk) {
        if (chunk.data.isEmpty()) return
        val start = chunk.startRange
        if (start !in 0L..frontier.toLong() || chunk.data.size > bytes.size - start) {
            throw IOException("SABR capture has invalid byte coverage")
        }
        val offset = start.toInt()
        val end = offset + chunk.data.size
        val overlap = minOf(chunk.data.size, frontier - offset)
        for (index in 0 until overlap) {
            if (bytes[offset + index] != chunk.data[index]) throw IOException("SABR capture changed audio bytes")
        }
        if (end <= frontier) return
        if (chunk.isInitialization) {
            if (frontier != 0) throw IOException("SABR capture changed initialization data")
            initialized = true
        } else {
            if (!initialized) throw IOException("SABR capture is missing initialization data")
            val sequence = chunk.sequenceNumber ?: throw IOException("SABR capture has no sequence")
            val previous = lastSequence
            if (previous != null && sequence.toLong() != previous.toLong() + 1L) {
                throw IOException("SABR capture has a discontinuous media sequence")
            }
            val startMs = chunk.startMs ?: throw IOException("SABR capture has no media timestamp")
            val lengthMs = chunk.durationMs ?: throw IOException("SABR capture has no media duration")
            if (lengthMs <= 0L || startMs < 0L || startMs > Long.MAX_VALUE - lengthMs) {
                throw IOException("SABR capture has an invalid media duration")
            }
            if (startMs - endTimeMs > END_TOLERANCE_MS) {
                throw IOException("SABR capture skipped part of the audio timeline")
            }
            endTimeMs = maxOf(endTimeMs, startMs + lengthMs)
            lastSequence = sequence
        }
        chunk.data.copyInto(bytes, offset + overlap, overlap)
        frontier = end
    }

    /** Called only when the producer ends normally, after its protocol validation. */
    fun finish(validateContainer: (ByteArray) -> Unit = ::requireAudioContainer): VerifiedSabrAudio {
        if (frontier != bytes.size || lastSequence == null || endTimeMs < durationMs - END_TOLERANCE_MS) {
            throw EOFException("SABR capture ended before the complete audio arrived")
        }
        validateContainer(bytes)
        // The digest pin protects retries even if a new bootstrap reuses the same advertised format ID.
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
        val revision = "sabr:${format.lastModified}:$digest"
        val identity = "${format.itag}|${format.mimeType}|${bytes.size}|$revision"
        return VerifiedSabrAudio(bytes, PlaybackRendition(identity, quality, format))
    }

    companion object {
        fun create(format: Format, bootstrap: SabrBootstrap, quality: String, maxBytes: Long): SabrDurableCapture? {
            val length = bootstrap.contentLengthBytes?.takeIf {
                it in 1L..minOf(maxBytes, MAX_DURABLE_SABR_BYTES.toLong())
            } ?: return null
            val audioFormat = bootstrap.audioFormat
            if (format.songId != bootstrap.videoId || format.itag != audioFormat.itag ||
                audioFormat.itag <= 0 || audioFormat.lastModified <= 0L || bootstrap.durationMs <= 0L ||
                (format.lastModified?.let { it > 0L && it != audioFormat.lastModified } == true) ||
                format.mimeType?.substringBefore(';')?.trim() != bootstrap.mimeType.substringBefore(';').trim()
            ) return null
            return SabrDurableCapture(
                format.copy(contentLength = length, lastModified = audioFormat.lastModified),
                quality,
                bootstrap.durationMs,
                ByteArray(length.toInt()),
            )
        }
    }
}

private fun requireAudioContainer(bytes: ByteArray) {
    val source = object : MediaDataSource() {
        override fun getSize(): Long = bytes.size.toLong()
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position < 0L || position >= bytes.size) return -1
            val start = position.toInt()
            val count = minOf(size, bytes.size - start)
            bytes.copyInto(buffer, offset, start, start + count)
            return count
        }
        override fun close() = Unit
    }
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(source)
        if ((0 until extractor.trackCount).none {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
        ) throw IOException("SABR capture contains no audio track")
    } catch (failure: RuntimeException) {
        throw IOException("SABR capture container could not be opened", failure)
    } finally {
        extractor.release()
        source.close()
    }
}

@OptIn(ExperimentalSabrApi::class)
internal suspend fun collectVerifiedSabrAudio(
    chunks: Flow<SabrChunk>,
    capture: SabrDurableCapture,
    checkCurrent: () -> Unit,
): VerifiedSabrAudio {
    chunks.collect { chunk ->
        checkCurrent()
        capture.append(chunk)
    }
    currentCoroutineContext().ensureActive()
    checkCurrent()
    return capture.finish()
}

@UnstableApi
internal fun Cache.matchesSabrDigest(
    key: String,
    identity: String? = getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?),
): Boolean = try {
    verifySabrDigest(key, identity)
} catch (failure: InterruptedIOException) {
    throw failure
} catch (failure: IOException) {
    Timber.tag("SabrCapture").w("Unable to verify persisted SABR audio")
    false
}

@UnstableApi
internal fun Cache.verifySabrDigest(
    key: String,
    identity: String? = getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?),
): Boolean = expectedSabrDigest(identity)?.let { sabrPayloadMatches(key, it) } ?: true

@UnstableApi
private fun Cache.sabrPayloadMatches(key: String, expectedDigest: String): Boolean {
    if (expectedDigest.length != 64) return false
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var position = 0L
    for (span in getCachedSpans(key)) {
        val file = span.file ?: return false
        if (span.position != position) return false
        file.inputStream().buffered().use { input ->
            var spanBytes = 0L
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException("SABR verification was interrupted")
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
                spanBytes += count
            }
            if (spanBytes != span.length) return false
        }
        position += span.length
    }
    return digest.digest().toHexString() == expectedDigest
}

internal fun expectedSabrDigest(identity: String?): String? =
    identity?.substringAfterLast('|')?.takeIf { it.startsWith("sabr:") }?.substringAfterLast(':')

@UnstableApi
internal fun Cache.publishVerifiedSabr(
    audio: VerifiedSabrAudio,
    checkCurrent: () -> Unit,
) {
    if (this is ReadOnlyProfileCache) return
    val rendition = audio.rendition
    val key = rendition.format.songId
    val length = audio.bytes.size.toLong()
    StreamingCacheReaders.reserveIdle(this, setOf(key))?.use {
        checkCurrent()
        if (getCachedSpans(key).isNotEmpty()) {
            val digest = expectedSabrDigest(streamingRendition(key)?.identity) ?: return
            if (sabrPayloadMatches(key, digest)) return
            checkCurrent()
            removeResource(key)
        }
        // An unknown-length hole keeps LRU from evicting existing audio before commit.
        val unsetLength = C.LENGTH_UNSET.toLong()
        val hole = startReadWriteNonBlocking(key, 0L, unsetLength) ?: return
        if (hole.isCached) return
        try {
            val file = startFile(key, 0L, unsetLength)
            try {
                file.writeBytes(audio.bytes)
                synchronized(this) {
                    checkCurrent()
                    try {
                        storeStreamingRendition(key, rendition)
                        commitFile(file, length)
                    } catch (failure: Exception) {
                        removeResource(key)
                        throw failure
                    }
                }
            } finally {
                if (file.exists() && getCachedSpans(key).none { it.file == file }) {
                    if (!file.delete()) Timber.tag("SabrCapture").w("Unable to remove a staged SABR file")
                }
            }
        } finally {
            releaseHoleSpan(hole)
        }
    }
}
