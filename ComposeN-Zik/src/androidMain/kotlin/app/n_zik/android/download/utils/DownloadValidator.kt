package app.n_zik.android.download.utils

import java.io.IOException
import java.io.InterruptedIOException

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.exoplayer.offline.Download
import timber.log.Timber

import app.n_zik.android.playback.services.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.verifySabrDigest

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
        val spans = downloadCache.getCachedSpans(mediaId)
        if (spans.isEmpty()) return null

        var end = 0L
        for (span in spans) {
            if (!span.isCached || span.position != end || span.length <= 0L ||
                span.file?.length() != span.length
            ) return null
            end += span.length
        }
        val length = expectedLength.takeIf { it > 0L }
            ?: ContentMetadata.getContentLength(downloadCache.getContentMetadata(mediaId))
        return end.takeIf { length == C.LENGTH_UNSET.toLong() || length == end }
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
        val unreadable: Set<Download>,
    )

    /** Returns null when a cache scan loses its profile owner or is interrupted. */
    internal fun verifyCompletedDownloads(
        cache: Cache,
        completed: List<Download>,
        isOwnerCurrent: () -> Boolean,
    ): CompletedVerification? {
        val unreadable = mutableSetOf<Download>()
        val verified = buildMap {
            for (download in completed) {
                if (!isOwnerCurrent()) return null
                val key = download.request.cacheKey
                val length = validatedDownloadLength(cache, key, download.contentLength) ?: continue
                try {
                    if (cache.verifySabrDigest(key)) put(download, length)
                } catch (_: InterruptedIOException) {
                    return null
                } catch (failure: IOException) {
                    unreadable.add(download)
                    Timber.tag("MyDownloadHelper").w(failure, "Could not revalidate completed audio")
                }
            }
        }
        return CompletedVerification(verified, unreadable)
    }
}
