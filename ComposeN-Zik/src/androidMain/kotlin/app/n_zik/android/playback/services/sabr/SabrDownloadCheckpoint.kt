package app.n_zik.android.playback.services.sabr

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import timber.log.Timber

import app.n_zik.android.playback.services.streaming.PlaybackTransportSession

internal data class SabrBoundary(
    val offset: Long,
    val length: Int,
    val sequence: Int,
    val time: Long,
    val duration: Long,
)

internal fun sabrFingerprint(vararg fields: Any?): String {
    val digest = MessageDigest.getInstance("SHA-256")
    for (field in fields) {
        val bytes = field?.toString()?.encodeToByteArray()
        digest.update(ByteBuffer.allocate(4).putInt(bytes?.size ?: -1).array())
        if (bytes != null) digest.update(bytes)
    }
    return digest.digest().toHexString()
}

internal fun PlaybackTransportSession.downloadOwnerFingerprint() = sabrFingerprint(
    accountGeneration, transportGeneration, account.cookie, account.dataSyncId, account.authUser, account.delegated,
)

/** A fixed-size record commits only the contiguous bytes already written to the private stage. */
@OptIn(ExperimentalSabrApi::class)
internal class SabrDownloadCheckpoint(
    file: File,
    bootstrap: SabrBootstrap,
    quality: String,
    owner: String,
    length: Long?,
) : Closeable {
    private val identity = sabrFingerprint(
        owner, quality, bootstrap.videoId, bootstrap.audioFormat, bootstrap.audioTrackId,
        bootstrap.isDrc, bootstrap.mimeType, bootstrap.durationMs, length,
    ).encodeToByteArray()
    private val index = File(file.path + ".index")
    private val expired = index.lastModified() < System.currentTimeMillis() - TimeUnit.HOURS.toMillis(24)
    private val records = RandomAccessFile(index.also {
        if (it.canonicalFile != it.absoluteFile) throw IOException("Invalid SABR checkpoint path")
    }, "rw")
    private var initLength = 0
    var boundary: SabrBoundary? = null
        private set
    private var verifiedInit = false
    private var verifiedBoundary = false
    private var restoring = false

    fun restore(output: RandomAccessFile, limit: Long, accept: (SabrChunk) -> Unit) {
        if (expired || records.length() < RECORD_SIZE * 2 || records.length() > MAX_INDEX_BYTES) {
            reset(output)
            return
        }
        restoring = true
        try {
            var position = 0L
            while (records.length() - records.filePointer >= RECORD_SIZE) {
                val header = ByteArray(HEADER_SIZE).also(records::readFully)
                val fields = ByteBuffer.wrap(header)
                val part = SabrBoundary(fields.long, fields.int, fields.int, fields.long, fields.long)
                val expected = ByteArray(32).also(records::readFully)
                if (position != part.offset || part.length !in 1..SabrPlaybackDataSource.MAX_CHUNK_BYTES ||
                    part.length > limit - position
                ) throw IOException("Invalid saved SABR range")
                val data = ByteArray(part.length).also(output::readFully)
                if (!expected.contentEquals(hash(header, data, 0))) throw IOException("SABR checkpoint mismatch")
                val initialization = position == 0L
                accept(SabrChunk(data, position, initialization, part.sequence, part.time, part.duration))
                if (initialization) initLength = part.length else boundary = part
                position += part.length
            }
            records.setLength(records.filePointer)
            output.setLength(position)
        } finally {
            restoring = false
        }
    }

    fun reset(output: RandomAccessFile) {
        records.setLength(0)
        output.setLength(0)
        boundary = null
        initLength = 0
    }

    fun verify(chunk: SabrChunk, frontier: Long) {
        val anchor = boundary ?: return
        if (restoring || verifiedBoundary) return
        if (chunk.isInitialization) {
            if (chunk.startRange != 0L || chunk.data.size != initLength) throw IOException("SABR initialization changed")
            verifiedInit = true
        } else if (chunk.endRangeExclusive > anchor.offset) {
            // The index commits the appended suffix. The capture compared all replayed bytes, including overlap.
            if (!verifiedInit || chunk.startRange > anchor.offset ||
                chunk.endRangeExclusive != frontier || chunk.sequenceNumber != anchor.sequence ||
                chunk.startMs != anchor.time || chunk.durationMs != anchor.duration
            ) throw IOException("SABR resume did not match the saved segment")
            verifiedBoundary = true
        }
    }

    fun record(chunk: SabrChunk, offset: Long, overlap: Int) {
        if (restoring) return
        if (records.length() + RECORD_SIZE > MAX_INDEX_BYTES) throw IOException("Too many SABR segments")
        val header = ByteBuffer.allocate(HEADER_SIZE).putLong(offset).putInt(chunk.data.size - overlap)
            .putInt(chunk.sequenceNumber ?: -1).putLong(chunk.startMs ?: 0L).putLong(chunk.durationMs ?: 0L).array()
        records.write(header)
        records.write(hash(header, chunk.data, overlap))
    }

    fun requireOverlap() {
        if (boundary != null && !verifiedBoundary) throw IOException("Missing SABR resume overlap")
    }

    private fun hash(header: ByteArray, bytes: ByteArray, skip: Int): ByteArray =
        MessageDigest.getInstance("SHA-256").apply {
            update(identity)
            update(header)
            update(bytes, skip, bytes.size - skip)
        }.digest()

    fun discard() {
        close()
        if (index.exists() && !index.delete()) Timber.tag("SabrCapture").w("Unable to remove SABR index")
    }

    override fun close() = records.close()

    private companion object {
        const val HEADER_SIZE = 32
        const val RECORD_SIZE = 64L
        const val MAX_INDEX_BYTES = 16L * 1024 * 1024
    }
}

internal fun File.matchesCaptureDigest(expected: ByteArray): Boolean {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().contentEquals(expected)
}
