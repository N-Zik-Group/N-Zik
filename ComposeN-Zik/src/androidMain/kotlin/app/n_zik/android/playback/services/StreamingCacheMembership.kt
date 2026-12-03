package app.n_zik.android.playback.services

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import app.n_zik.android.core.database.FormatTable
import app.n_zik.android.download.utils.DownloadValidator

/** Reads live cache coverage for the requested rows without retaining profile data. */
@UnstableApi
internal suspend fun FormatTable.cachedStreamingIds(
    cache: Cache,
    ids: List<String>,
    requirePositiveLength: Boolean = false,
): Set<String> = buildSet {
    ids.distinct().chunked(500).forEach { batch ->
        val legacyLengths = streamingCacheEntries(batch).associate { it.songId to it.contentLength }
        batch.forEach { id ->
            val legacyLength = legacyLengths[id]?.takeIf { !requirePositiveLength || it > 0 }
            if (cache.hasCachedStream(id, legacyLength)) add(id)
        }
    }
}

@UnstableApi
internal fun Cache.hasCachedStream(id: String, length: Long?): Boolean {
    val recordedLength = streamingRendition(id)?.format?.contentLength
        ?: length?.takeIf { it == ContentMetadata.getContentLength(getContentMetadata(id)) }
    return recordedLength != null && recordedLength > 0 && DownloadValidator.hasValidDownload(this, id, recordedLength)
}
