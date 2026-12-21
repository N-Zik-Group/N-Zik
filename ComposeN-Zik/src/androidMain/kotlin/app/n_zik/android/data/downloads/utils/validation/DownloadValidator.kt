package app.n_zik.android.data.downloads.utils.validation

import app.n_zik.android.data.downloads.utils.submission.cacheKey

import java.io.FileNotFoundException
import java.io.IOException
import java.io.InterruptedIOException

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.exoplayer.offline.Download
import timber.log.Timber

import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.sabr.verifySabrDigest
import app.n_zik.android.data.downloads.utils.manager.download

/** Checks physical cache files when the download index may still advertise missing spans. */
@UnstableApi
object DownloadValidator {

    /**
     * Checks contiguity and file lengths without waiting for cache write locks.
     * An index entry can outlive its span file after OS storage cleanup.
     */
    fun hasValidDownload(downloadCache: Cache, mediaId: String, expectedLength: Long = C.LENGTH_UNSET.toLong()): Boolean =
        validatedDownloadLength(downloadCache, mediaId, expectedLength) != null

    /** Returns the extent of the verified files for callers that also need to match a stored format. */
    internal fun validatedDownloadLength(downloadCache: Cache, mediaId: String, expectedLength: Long): Long? {
        val end = contiguousLength(downloadCache, mediaId) ?: return null
        val length = expectedLength.takeIf { it > 0L }
            ?: ContentMetadata.getContentLength(downloadCache.getContentMetadata(mediaId))
        return end.takeIf { length == C.LENGTH_UNSET.toLong() || length == end }
    }

    internal fun needsManualRetry(cache: Cache, attempt: Download): Boolean {
        val extent = contiguousLength(cache, attempt.request.cacheKey) ?: return false
        val expected = expectedDownloadLength(cache, attempt)
        return expected == null || extent > expected
    }

    private fun contiguousLength(downloadCache: Cache, mediaId: String): Long? {
        val spans = downloadCache.getCachedSpans(mediaId)
        if (spans.isEmpty()) return null

        var end = 0L
        for (span in spans) {
            if (!span.isCached || span.position != end || span.length <= 0L ||
                span.file?.length() != span.length
            ) return null
            if (span.length > Long.MAX_VALUE - end) return null
            end += span.length
        }
        return end
    }

    internal fun expectedDownloadLength(cache: Cache, download: Download): Long? {
        val key = download.request.cacheKey
        return download.contentLength.takeIf { it > 0L }
            ?: ContentMetadata.getContentLength(cache.getContentMetadata(key)).takeIf { it > 0L }
            // Only legacy rows count bytes against the original song key.
            ?: download.bytesDownloaded.takeIf {
                it > 0L && download.state == Download.STATE_COMPLETED && key == download.request.id
            }
    }

    // File.length() alone returns zero for both an empty file and a failed stat.
    internal fun confirmedMissingOrShort(cache: Cache, attempt: Download): Boolean {
        val key = attempt.request.cacheKey
        return try {
            val spans = cache.getCachedSpans(key)
            if (spans.isEmpty()) return true
            var end = 0L
            var damaged = false
            for (span in spans) {
                val file = span.file ?: return false
                if (!span.isCached || span.length <= 0L || span.position < end || span.position > Long.MAX_VALUE - span.length) {
                    return false
                }
                if (span.position > end) damaged = true
                end = span.position + span.length
                try {
                    val size = file.inputStream().use { it.channel.size() }
                    if (size > span.length) return false
                    if (size < span.length) damaged = true
                } catch (_: FileNotFoundException) {
                    if (file.parentFile?.list()?.none { it == file.name } != true) return false
                    damaged = true
                }
            }
            val expected = attempt.contentLength.takeIf { it > 0L }
                ?: ContentMetadata.getContentLength(cache.getContentMetadata(key)).takeIf { it > 0L }
                ?: attempt.bytesDownloaded.takeIf { key == attempt.request.id && it > 0L }
            damaged || (expected != null && end < expected)
        } catch (_: IOException) {
            Timber.tag("DownloadValidator").w("Unable to inspect downloaded file")
            false
        } catch (_: SecurityException) {
            Timber.tag("DownloadValidator").w("Downloaded file inaccessible")
            false
        }
    }

    internal fun confirmedCorruption(cache: Cache, attempt: Download, identity: String): Boolean {
        val key = attempt.request.cacheKey
        fun unchanged() = cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?) == identity
        return try {
            unchanged() && hasValidDownload(cache, key, attempt.contentLength) &&
                !cache.verifySabrDigest(key, identity) && unchanged()
        } catch (_: IOException) {
            Timber.tag("DownloadValidator").w("Unable to confirm downloaded audio corruption")
            false
        }
    }

    internal data class CompletedVerification(
        val verified: Map<Download, Long>,
        val damaged: Map<Download, String?>,
        val uncertain: List<Download>,
    )

    /** Returns null when a cache scan loses its profile owner or is interrupted. */
    internal fun verifyCompletedDownloads(
        cache: Cache,
        completed: List<Download>,
        isOwnerCurrent: () -> Boolean,
    ): CompletedVerification? {
        val uncertain = mutableListOf<Download>()
        val damaged = mutableMapOf<Download, String?>()
        val verified = buildMap {
            for (download in completed) {
                if (!isOwnerCurrent()) return null
                val key = download.request.cacheKey
                try {
                    val expected = expectedDownloadLength(cache, download)
                    val length = validatedDownloadLength(cache, key, expected ?: download.contentLength)
                    if (length == null) {
                        if (needsManualRetry(cache, download)) uncertain.add(download)
                        else if (confirmedMissingOrShort(cache, download)) damaged[download] = null
                        continue
                    }
                    if (expected == null) {
                        uncertain.add(download)
                        continue
                    }
                    val identity = cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
                    if (cache.verifySabrDigest(key, identity)) put(download, length)
                    else if (identity != null) damaged[download] = identity
                } catch (_: InterruptedIOException) {
                    return null
                } catch (failure: IOException) {
                    Timber.tag("DownloadValidator").w("Unable to read downloaded audio")
                } catch (failure: SecurityException) {
                    Timber.tag("MyDownloadHelper").w(failure, "Could not revalidate completed audio")
                }
            }
        }
        return CompletedVerification(verified, damaged, uncertain)
    }
}
