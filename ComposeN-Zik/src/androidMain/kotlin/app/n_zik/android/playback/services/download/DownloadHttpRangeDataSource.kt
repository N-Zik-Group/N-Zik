package app.n_zik.android.playback.services.download

import java.io.IOException
import java.net.HttpURLConnection

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource

import app.n_zik.android.playback.services.streaming.BoundedStreamRange

private const val HTTP_RANGE_NOT_SATISFIABLE = 416
private val DOWNLOAD_CONTENT_RANGE = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)", RegexOption.IGNORE_CASE)

@UnstableApi
internal class DownloadHttpRangeDataSource(
    private val source: DataSource,
    private val upstream: HttpDataSource,
    private val isVerifiedSabr: () -> Boolean = { false },
    private val verifyResumedRanges: Boolean = true,
    private val beforeOpen: () -> Unit = {},
    private val expectedLength: () -> Long?,
) : DataSource by source {
    private var remaining = C.LENGTH_UNSET.toLong()

    // Kotlin delegation does not forward the Java default implementation to the HTTP source.
    override fun getResponseHeaders(): Map<String, List<String>> = source.responseHeaders

    override fun open(dataSpec: DataSpec): Long {
        // A bounded range can open inside read(), before the network callback reaches the looper.
        beforeOpen()
        remaining = C.LENGTH_UNSET.toLong()
        val bounded = dataSpec.customData is BoundedStreamRange
        val opened = openRange(dataSpec, bounded)
        if (isVerifiedSabr()) return opened
        val status = upstream.responseCode
        if (bounded && status != HttpURLConnection.HTTP_PARTIAL) throw DownloadRepresentationMismatch()
        if (!verifyResumedRanges && status != HttpURLConnection.HTTP_PARTIAL) return opened

        return validatedLength(dataSpec, status, opened)
    }

    private fun openRange(dataSpec: DataSpec, bounded: Boolean): Long {
        return try {
            source.open(dataSpec)
        } catch (error: IOException) {
            if ((bounded || verifyResumedRanges && dataSpec.position > 0L) &&
                (DataSourceException.isCausedByPositionOutOfRange(error) ||
                    generateSequence<Throwable>(error) { it.cause }.any {
                        it is HttpDataSource.InvalidResponseCodeException && it.responseCode == HTTP_RANGE_NOT_SATISFIABLE
                    })
            ) throw DownloadRepresentationMismatch(error)
            throw error
        }
    }

    private fun validatedLength(dataSpec: DataSpec, status: Int, opened: Long): Long {
        val headers = source.responseHeaders
        fun header(name: String): String? {
            val values = headers.entries.filter { it.key.equals(name, ignoreCase = true) }.flatMap { it.value }
            if (values.size > 1) throw DownloadRepresentationMismatch()
            return values.singleOrNull()
        }

        val total = expectedLength()
        val rangeLength = verifyDownloadRange(status, header("Content-Range"), dataSpec, total)
        val rawContentLength = header("Content-Length")
        val contentLength = rawContentLength?.trim()?.toLongOrNull()?.takeIf { it >= 0L }
        if (rawContentLength != null && contentLength == null) throw DownloadRepresentationMismatch()
        if (rangeLength != null) {
            if (contentLength != null && contentLength != rangeLength) throw DownloadRepresentationMismatch()
            remaining = rangeLength
            return rangeLength
        }
        return remainingFullBody(dataSpec, total, contentLength, opened)
    }

    private fun remainingFullBody(dataSpec: DataSpec, total: Long?, contentLength: Long?, opened: Long): Long {
        // OkHttp advances inside the full body but reports the requested length for bounded reads.
        if (total != null && contentLength != null && total != contentLength) throw DownloadRepresentationMismatch()
        val fullLength = total ?: contentLength ?: return opened
        val available = fullLength - dataSpec.position
        if (available <= 0L) throw DownloadRepresentationMismatch()
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else minOf(dataSpec.length, available)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (remaining == C.LENGTH_UNSET.toLong() || length == 0) return source.read(buffer, offset, length)
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val count = source.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
        // Chunked responses may close before the advertised range is complete.
        if (count == C.RESULT_END_OF_INPUT) throw DownloadRepresentationMismatch()
        remaining -= count
        return count
    }
}

@UnstableApi
internal fun verifyDownloadRange(status: Int, range: String?, spec: DataSpec, total: Long?): Long? {
    if (status == HttpURLConnection.HTTP_OK && range == null) return null
    if (status != HttpURLConnection.HTTP_PARTIAL || range == null) throw DownloadRepresentationMismatch()
    val parsed = DOWNLOAD_CONTENT_RANGE.matchEntire(range.trim()) ?: throw DownloadRepresentationMismatch()
    val start = parsed.groupValues[1].toLongOrNull() ?: throw DownloadRepresentationMismatch()
    val end = parsed.groupValues[2].toLongOrNull() ?: throw DownloadRepresentationMismatch()
    val resourceLength = parsed.groupValues[3].toLongOrNull() ?: throw DownloadRepresentationMismatch()
    if (start != spec.position || end !in start until resourceLength ||
        (total != null && total != resourceLength)
    ) throw DownloadRepresentationMismatch()
    val rangeLength = end - start + 1L
    val available = resourceLength - start
    val expectedRangeLength = if (spec.length == C.LENGTH_UNSET.toLong()) available else minOf(spec.length, available)
    if (rangeLength != expectedRangeLength) throw DownloadRepresentationMismatch()
    return rangeLength
}
