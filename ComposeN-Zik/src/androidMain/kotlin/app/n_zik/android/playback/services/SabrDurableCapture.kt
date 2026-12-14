package app.n_zik.android.playback.services

import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.cache.Cache
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.produce
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeout
import timber.log.Timber

import app.n_zik.android.core.profiles.ReadOnlyProfileCache
import app.n_zik.android.core.profiles.ScopedTemporaryFiles
import app.n_zik.android.download.utils.DownloadValidator
import app.n_zik.android.models.Format

internal const val MAX_DURABLE_SABR_BYTES = 512L * 1024 * 1024
private const val END_TOLERANCE_MS = 3_000L

internal class VerifiedSabrAudio(
    private val stage: ScopedTemporaryFiles.SabrStage,
    val length: Long,
    val rendition: PlaybackRendition,
) : Closeable by stage {
    fun copyTo(destination: File, checkCurrent: () -> Unit) {
        val digest = MessageDigest.getInstance("SHA-256")
        stage.file.inputStream().use { input ->
            destination.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var copied = 0L
                while (true) {
                    checkCurrent()
                    if (Thread.currentThread().isInterrupted) throw InterruptedIOException("SABR copy was interrupted")
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    digest.update(buffer, 0, count)
                    copied += count
                }
                if (copied != length) throw EOFException("The verified SABR stage changed length")
                if (digest.digest().toHexString() != expectedSabrDigest(rendition.identity)) {
                    throw IOException("The verified SABR stage changed bytes")
                }
            }
        }
    }

    @UnstableApi
    fun verifySavedRanges(cache: Cache, key: String, checkCurrent: () -> Unit) {
        val saved = ByteArray(DEFAULT_BUFFER_SIZE)
        val expected = ByteArray(DEFAULT_BUFFER_SIZE)
        RandomAccessFile(stage.file, "r").use { source ->
            for (span in cache.getCachedSpans(key)) {
                val file = span.file ?: throw DownloadRepresentationMismatch()
                if (span.position < 0L || span.length <= 0L || span.length > length - span.position ||
                    file.length() != span.length
                ) throw DownloadRepresentationMismatch()
                source.seek(span.position)
                RandomAccessFile(file, "r").use { input ->
                    var remaining = span.length
                    while (remaining > 0L) {
                        checkCurrent()
                        if (Thread.currentThread().isInterrupted) throw InterruptedIOException("SABR verification interrupted")
                        val count = minOf(saved.size.toLong(), remaining).toInt()
                        input.readFully(saved, 0, count)
                        source.readFully(expected, 0, count)
                        for (index in 0 until count) {
                            if (saved[index] != expected[index]) throw DownloadRepresentationMismatch()
                        }
                        remaining -= count
                    }
                }
            }
        }
    }

    /** Keeps the verified stage alive until Media3 closes the alternate input. */
    @UnstableApi
    fun dataSource(): DataSource {
        val fileSource = FileDataSource()
        return object : DataSource by fileSource {
            private var logicalUri: Uri? = null

            override fun open(dataSpec: DataSpec): Long =
                fileSource.open(dataSpec.withUri(Uri.fromFile(stage.file))).also { logicalUri = dataSpec.uri }

            override fun getUri(): Uri? = logicalUri

            override fun close() {
                try {
                    fileSource.close()
                } finally {
                    logicalUri = null
                    this@VerifiedSabrAudio.close()
                }
            }
        }
    }
}

@OptIn(ExperimentalSabrApi::class)
internal class SabrDurableCapture private constructor(
    private val format: Format,
    private val quality: String,
    private val durationMs: Long,
    private val maxBytes: Long,
    private val stage: ScopedTemporaryFiles.SabrStage,
    private val output: RandomAccessFile,
    private val checkpoint: SabrDownloadCheckpoint?,
    private val usableSpace: (File) -> Long,
) : Closeable {
    private val digest = MessageDigest.getInstance("SHA-256")
    private val comparison = ByteArray(DEFAULT_BUFFER_SIZE)
    private var frontier = 0L
    private var initialized = false
    private var lastSequence: Int? = null
    private var endTimeMs = 0L
    private var closed = false
    private var released = false

    val resumeTimeMs: Long
        get() = ((checkpoint?.boundary?.time ?: 0L) - SabrPlaybackDataSource.SEEK_PREROLL_MS).coerceAtLeast(0L)

    private class InsufficientSpace : IOException("Insufficient space to stage SABR audio")

    private var invalid = false

    private fun restore() {
        val saved = checkpoint ?: return
        try {
            saved.restore(output, minOf(maxBytes, format.contentLength ?: maxBytes)) { appendChecked(it, true) }
        } catch (failure: IOException) {
            Timber.tag("SabrCapture").w("Discarding incompatible checkpoint (%s)", failure.javaClass.simpleName)
            saved.reset(output)
            frontier = 0L
            initialized = false
            lastSequence = null
            endTimeMs = 0L
            digest.reset()
        }
    }

    @Synchronized
    fun append(chunk: SabrChunk): Boolean = try {
        appendChecked(chunk, false)
    } catch (failure: IOException) {
        if (failure !is InsufficientSpace) invalid = true
        throw failure
    }

    private fun appendChecked(chunk: SabrChunk, restoring: Boolean): Boolean {
        if (closed) throw IOException("SABR capture was closed")
        if (chunk.data.isEmpty()) return false
        val start = chunk.startRange
        if (start !in 0L..frontier || chunk.data.size > minOf(maxBytes, format.contentLength ?: maxBytes) - start) {
            throw IOException("SABR capture has invalid byte coverage")
        }
        val end = start + chunk.data.size
        val overlap = minOf(chunk.data.size.toLong(), frontier - start).toInt()
        if (!restoring) output.seek(start)
        var compared = 0
        while (compared < overlap) {
            val count = minOf(comparison.size, overlap - compared)
            output.readFully(comparison, 0, count)
            for (index in 0 until count) {
                if (comparison[index] != chunk.data[compared + index]) {
                    throw IOException("SABR capture changed audio bytes")
                }
            }
            compared += count
        }
        checkpoint?.verify(chunk, frontier)
        if (end <= frontier) return false
        if (chunk.isInitialization) {
            if (frontier != 0L) throw IOException("SABR capture changed initialization data")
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
            val nextEndMs = startMs + lengthMs
            if (startMs - endTimeMs > END_TOLERANCE_MS || nextEndMs <= endTimeMs) {
                throw IOException("SABR capture has a discontinuous audio timeline")
            }
            endTimeMs = nextEndMs
            lastSequence = sequence
        }
        val appended = chunk.data.size - overlap
        if (!restoring) {
            if (usableSpace(stage.file) < appended) throw InsufficientSpace()
            output.write(chunk.data, overlap, appended)
            checkpoint?.record(chunk, frontier, overlap)
        }
        digest.update(chunk.data, overlap, appended)
        frontier = end
        return true
    }

    /** Transfers ownership of the complete stage after the producer ends normally. */
    @Synchronized
    fun finish(validateContainer: (File) -> Unit = ::requireAudioContainer): VerifiedSabrAudio {
        check(!closed) { "SABR capture was closed" }
        checkpoint?.requireOverlap()
        val expectedBytes = format.contentLength
        val minimumEndTimeMs = if (expectedBytes == null) durationMs else durationMs - END_TOLERANCE_MS
        if (output.length() != frontier || (expectedBytes != null && expectedBytes != frontier) ||
            lastSequence == null || endTimeMs < minimumEndTimeMs
        ) throw EOFException("SABR capture ended before the complete audio arrived")
        output.close()
        closed = true
        checkpoint?.discard()
        validateContainer(stage.file)
        val hash = digest.digest()
        if (checkpoint != null && !stage.file.matchesCaptureDigest(hash)) throw IOException("SABR stage digest mismatch")
        val revision = "sabr:${format.lastModified}:${hash.toHexString()}"
        val identity = "${format.itag}|${format.mimeType}|$frontier|$revision"
        released = true
        return VerifiedSabrAudio(stage, frontier, PlaybackRendition(identity, quality, format.copy(contentLength = frontier)))
    }

    @Synchronized
    override fun close() {
        try {
            if (!closed) output.close()
        } finally {
            val retain = checkpoint != null && !invalid && !closed && lastSequence != null
            closed = true
            if (!released) {
                try {
                    if (retain) checkpoint?.close() else checkpoint?.discard()
                } finally {
                    if (retain) stage.retainForResume() else stage.close()
                }
                released = true
            }
        }
    }

    companion object {
        fun create(
            directory: File,
            format: Format,
            bootstrap: SabrBootstrap,
            quality: String,
            maxBytes: Long,
            downloadKey: String? = null,
            owner: String = "",
            usableSpace: (File) -> Long = { it.usableSpace },
        ): SabrDurableCapture? {
            val limit = minOf(maxBytes, MAX_DURABLE_SABR_BYTES)
            val knownLength = bootstrap.contentLengthBytes?.takeIf { it > 0L }
            val formatLength = format.contentLength?.takeIf { it > 0L }
            val length = knownLength ?: formatLength
            val audioFormat = bootstrap.audioFormat
            if (limit <= 0L || length?.let { it > limit } == true ||
                knownLength != null && formatLength != null && knownLength != formatLength ||
                format.songId != bootstrap.videoId || format.itag != audioFormat.itag ||
                audioFormat.itag <= 0 || audioFormat.lastModified <= 0L || bootstrap.durationMs <= 0L ||
                (format.lastModified?.let { it > 0L && it != audioFormat.lastModified } == true) ||
                format.mimeType?.substringBefore(';')?.trim() != bootstrap.mimeType.substringBefore(';').trim()
            ) return null
            val stage = if (downloadKey == null) ScopedTemporaryFiles.createSabrStage(directory)
                else ScopedTemporaryFiles.openDownloadStage(directory, sabrFingerprint(downloadKey))
            var checkpoint: SabrDownloadCheckpoint? = null
            var handle: RandomAccessFile? = null
            val capture = try {
                if (downloadKey != null) {
                    checkpoint = SabrDownloadCheckpoint(stage.file, bootstrap, quality, owner, length)
                }
                handle = RandomAccessFile(stage.file, "rw")
                SabrDurableCapture(
                    format.copy(contentLength = length, lastModified = audioFormat.lastModified),
                    quality,
                    bootstrap.durationMs,
                    limit,
                    stage,
                    handle,
                    checkpoint,
                    usableSpace,
                ).also { it.restore() }
            } catch (failure: Exception) {
                handle?.close()
                checkpoint?.discard()
                stage.close()
                throw failure
            }
            val required = length?.minus(capture.frontier) ?: 1L
            if (usableSpace(stage.file) < required) {
                capture.close()
                throw InsufficientSpace()
            }
            return capture
        }
    }
}

private fun requireAudioContainer(file: File) {
    val extractor = MediaExtractor()
    try {
        file.inputStream().use { input ->
            extractor.setDataSource(input.fd)
            if ((0 until extractor.trackCount).none {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                }
            ) throw IOException("SABR capture contains no audio track")
        }
    } catch (failure: RuntimeException) {
        throw IOException("SABR capture container could not be opened", failure)
    } finally {
        extractor.release()
    }
}

@OptIn(ExperimentalSabrApi::class, ExperimentalCoroutinesApi::class)
internal suspend fun collectVerifiedSabrAudio(
    chunks: Flow<SabrChunk>,
    capture: SabrDurableCapture,
    checkCurrent: () -> Unit,
    progressTimeoutMs: Long = 30_000L,
): VerifiedSabrAudio = capture.use {
    coroutineScope {
        val source = produce {
            chunks.collect { send(it) }
        }
        try {
            var complete = false
            while (!complete) {
                withTimeout(progressTimeoutMs) {
                    var advanced = false
                    while (!complete && !advanced) {
                        val next = source.receiveCatching()
                        val chunk = next.getOrNull()
                        if (chunk == null) {
                            next.exceptionOrNull()?.let { throw it }
                            complete = true
                        } else {
                            checkCurrent()
                            advanced = capture.append(chunk)
                        }
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            throw IOException("SABR capture stalled")
        } finally {
            source.cancel()
        }
    }
    currentCoroutineContext().ensureActive()
    checkCurrent()
    capture.finish()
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
    checkActive: () -> Unit = {},
    checkCurrent: () -> Unit,
) {
    if (this is ReadOnlyProfileCache) return
    val rendition = audio.rendition
    val key = rendition.format.songId
    val length = audio.length
    val unsetLength = C.LENGTH_UNSET.toLong()
    StreamingCacheReaders.reserveIdle(this, setOf(key))?.use {
        checkCurrent()
        if (hasPlayableSabrPublicationSlot(key)) return

        // Keep the new bytes uncommitted on the cache volume until the title can be replaced.
        val stageKey = "nzik-sabr-stage-${UUID.randomUUID()}"
        val stageHole = startReadWriteNonBlocking(stageKey, 0L, unsetLength) ?: return
        try {
            val stageLocation = startFile(stageKey, 0L, unsetLength)
            val staged = File(stageLocation.parentFile, "$stageKey.part")
            try {
                audio.copyTo(staged, checkActive)
                synchronized(this) {
                    checkCurrent()
                    if (hasPlayableSabrPublicationSlot(key)) return
                    checkCurrent()
                    removeResource(key)
                    val hole = startReadWriteNonBlocking(key, 0L, unsetLength) ?: return
                    if (hole.isCached) return
                    try {
                        val destination = startFile(key, 0L, unsetLength)
                        try {
                            storeStreamingRendition(key, rendition)
                            if (!staged.renameTo(destination)) throw IOException("Unable to move the staged SABR audio")
                            commitFile(destination, length)
                            if (!DownloadValidator.hasValidDownload(this, key, length)) {
                                throw IOException("Committed SABR audio does not cover the expected range")
                            }
                            checkCurrent()
                        } catch (failure: Exception) {
                            removeResource(key)
                            throw failure
                        } finally {
                            if (destination.exists() && getCachedSpans(key).none { it.file == destination }) {
                                deleteUncommittedSabrFile(destination)
                            }
                        }
                    } finally {
                        releaseHoleSpan(hole)
                    }
                }
            } finally {
                deleteUncommittedSabrFile(staged)
            }
        } finally {
            releaseHoleSpan(stageHole)
        }
    }
}

@UnstableApi
private fun Cache.hasPlayableSabrPublicationSlot(key: String): Boolean {
    val rendition = streamingRendition(key)
    return verifiedCompleteStreamingLength(key, rendition) != null
}

private fun deleteUncommittedSabrFile(file: File) {
    if (file.exists() && !file.delete()) Timber.tag("SabrCapture").w("Unable to remove a staged SABR file")
}
