package app.n_zik.android.playback.services

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import app.n_zik.android.download.utils.DownloadValidator

/** Verifies coverage against the cache's rendition or legacy Media3 content length. */
@UnstableApi
internal fun Cache.completeStreamingLength(key: String, rendition: PlaybackRendition? = streamingRendition(key)): Long? {
    val length = rendition?.format?.contentLength ?: ContentMetadata.getContentLength(getContentMetadata(key))
    return length.takeIf { it > 0L && DownloadValidator.hasValidDownload(this, key, it) }
}

@UnstableApi
internal fun Cache.hasCompleteStreamingEntry(key: String): Boolean = completeStreamingLength(key) != null
