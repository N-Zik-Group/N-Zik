package app.n_zik.android.playback.services.streaming

import java.io.EOFException
import java.io.IOException

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec

internal data class BoundedStreamRange(val chunkSize: Long, val contentLength: Long?)

/** Presents each bounded HTTP request as part of one contiguous Media3 source. */
@UnstableApi
internal class PlaybackRangeDataSource(private val upstream: DataSource) : DataSource by upstream {
    private var request: DataSpec? = null
    private var bounds: BoundedStreamRange? = null
    private var resolvedTotal: Long? = null
    private var offset = 0L
    private var remaining = C.LENGTH_UNSET.toLong()
    private var chunkRemaining = 0L

    override fun open(dataSpec: DataSpec): Long {
        val range = dataSpec.customData as? BoundedStreamRange ?: return upstream.open(dataSpec)
        request = dataSpec
        bounds = range
        resolvedTotal = range.contentLength
        offset = 0L
        remaining = dataSpec.length
        applyTotal(dataSpec.position)
        if (remaining != 0L) openChunk(dataSpec, range)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val dataSpec = request ?: return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (chunkRemaining == 0L) {
            upstream.close()
            openChunk(dataSpec, checkNotNull(bounds))
            if (remaining == 0L) return C.RESULT_END_OF_INPUT
        }
        val count = upstream.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
        if (count == C.RESULT_END_OF_INPUT) throw EOFException("Playback HTTP range ended before its declared length")
        this.offset += count
        if (remaining != C.LENGTH_UNSET.toLong()) remaining -= count
        chunkRemaining -= count
        return count
    }

    private fun openChunk(dataSpec: DataSpec, range: BoundedStreamRange) {
        val length = if (remaining == C.LENGTH_UNSET.toLong()) range.chunkSize else minOf(range.chunkSize, remaining)
        val position = dataSpec.position + offset
        val opened = upstream.open(dataSpec.subrange(offset, length))
        val header = responseHeader("Content-Range")
        if (header?.trim().equals("bytes */$position", ignoreCase = true) && resolvedTotal?.let { it == position } != false) {
            resolvedTotal = position
            remaining = 0L
            return
        }
        val parsed = header?.let { CONTENT_RANGE.matchEntire(it.trim()) }
        if (parsed == null) {
            return acceptFullResponse(header, position, length, opened)
        }
        acceptPartialResponse(parsed, position, length, opened)
    }

    private fun acceptFullResponse(header: String?, position: Long, length: Long, opened: Long) {
        val fullLength = responseHeader("Content-Length")?.toLongOrNull() ?: resolvedTotal
        if (header != null || position != 0L || fullLength == null || fullLength !in 1..length ||
            resolvedTotal?.let { it != fullLength } == true || (opened >= 0L && opened < fullLength)
        ) {
            throw IOException("Playback server did not honor the HTTP range")
        }
        resolvedTotal = fullLength
        applyTotal(position)
        chunkRemaining = fullLength
    }

    private fun acceptPartialResponse(parsed: MatchResult, position: Long, length: Long, opened: Long) {
        val start = parsed.groupValues[1].toLongOrNull()
        val end = parsed.groupValues[2].toLongOrNull()
            ?: throw IOException("Playback HTTP range has an invalid end offset")
        val total = parsed.groupValues[3].toLongOrNull()
        val count = if (end >= position) end - position + 1 else 0
        if (start != position || count !in 1..length || (opened >= 0L && opened < count) ||
            (total != null && (total <= end || resolvedTotal?.let { it != total } == true))
        ) {
            throw IOException("Playback HTTP range does not match the requested audio")
        }
        if (total != null) {
            resolvedTotal = total
            applyTotal(position)
        }
        chunkRemaining = count
    }

    private fun responseHeader(name: String): String? =
        upstream.responseHeaders.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

    private fun applyTotal(position: Long) {
        val available = resolvedTotal?.minus(position) ?: return
        if (available < 0L) throw EOFException("Playback offset is outside the resource")
        remaining = if (remaining == C.LENGTH_UNSET.toLong()) available else minOf(remaining, available)
    }

    override fun close() {
        request = null
        bounds = null
        chunkRemaining = 0L
        upstream.close()
    }

    private companion object {
        val CONTENT_RANGE = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+|\\*)", RegexOption.IGNORE_CASE)
    }
}
