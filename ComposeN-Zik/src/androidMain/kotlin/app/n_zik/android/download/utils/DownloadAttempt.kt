package app.n_zik.android.download.utils

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest

@get:UnstableApi
internal val DownloadRequest.cacheKey: String
    get() = customCacheKey ?: id

/** Copies a progressive Media3 request while retaining its admitted quality and command token. */
@UnstableApi
internal fun DownloadRequest.withCacheKey(key: String): DownloadRequest =
    if (customCacheKey == key) this else DownloadRequest.Builder(id, uri)
        .setMimeType(mimeType)
        .setStreamKeys(streamKeys)
        .setKeySetId(keySetId)
        .setCustomCacheKey(key)
        .setData(data)
        .build()

internal fun downloadAttemptCacheKey(songId: String, token: String): String = "nzik-download:$token:$songId"

private const val REPLACEMENT_STAGE_PREFIX = "nzik-replacement:"

@UnstableApi
internal fun DownloadRequest.stageReplacement(): DownloadRequest {
    val token = requireNotNull(downloadAddToken(data))
    val stageId = "$REPLACEMENT_STAGE_PREFIX$token:$id"
    return withCacheKey(stageId).copyWithId(stageId)
}

/** The logical song ID of an internal replacement row, never a published download. */
@UnstableApi
internal fun DownloadRequest.replacementSongId(): String? {
    val token = downloadAddToken(data) ?: return null
    val prefix = "$REPLACEMENT_STAGE_PREFIX$token:"
    return id.takeIf { it.startsWith(prefix) && customCacheKey == it }
        ?.removePrefix(prefix)?.takeIf(String::isNotEmpty)
}
