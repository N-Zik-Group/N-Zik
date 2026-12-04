package app.n_zik.android.download.utils

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata

/**
 * Download-cache validity checks (Phase 1 download fix, 2026-10-21).
 *
 * The OS / OEM storage management (documented on Samsung devices) can wipe the span
 * files under the download cache directory while the `exoplayer_internal.db`
 * DownloadIndex survives — leaving `STATE_COMPLETED` rows whose files no longer
 * exist ("ghost" entries). The index-only APIs (`getCachedSpans`, `isCached`,
 * [MyDownloadHelper.isSongDownloaded]) then keep claiming the track is downloaded
 * forever: the badge lies, "Nothing to download" is wrong, and offline playback falls
 * through to a network fetch that fails. These validators re-check the entries
 * against the actual files.
 */
@UnstableApi
object DownloadValidator {

    /**
     * Checks that download spans are contiguous from zero, that each file still matches
     * its indexed length, and that coverage reaches the expected end when known.
     *
     * The per-span file-length test is the same one the library itself applies when it
     * drops stale spans (`SimpleCache.getSpan` → `removeStaleSpans`); the index alone
     * is NOT a reliable existence check — it counts ghost spans.
     *
     * Safe to call from any thread: `SimpleCache` is internally monitor-synchronized,
     * so `getCachedSpans` is a synchronized read of the in-memory index DB returning
     * a defensive copy, and the only file-system work is one `File.length()` stat per
     * span. The blocking `startReadWrite` must never be used for an existence check
     * (it waits for write locks).
     *
     * @param downloadCache the download cache (e.g. [MyDownloadHelper.downloadCache])
     * @param mediaId the cache key the download was stored under (the media item id)
     * @param expectedLength length recorded by the download index, if available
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
}
