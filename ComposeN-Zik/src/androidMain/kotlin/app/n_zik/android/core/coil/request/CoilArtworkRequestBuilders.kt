package app.n_zik.android.core.coil.request

import coil3.annotation.ExperimentalCoilApi
import coil3.decode.DataSource
import coil3.request.ImageRequest
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.ImageCacheFactory.DownloadDecision
import app.n_zik.android.core.coil.ImageCacheFactory.NetworkQuality
import app.n_zik.android.core.coil.ImageCacheFactory.PlaylistThumbnailStore
import app.n_zik.android.core.coil.cache.artworkRequestData
import app.n_zik.android.core.coil.artwork.getNextYouTubeFallback
import app.n_zik.android.core.coil.artwork.learnablePlaylistArtworkId
import app.n_zik.android.core.coil.nextPainterArtwork
import app.n_zik.android.core.coil.painter.PlayerArtworkDecodeScope
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.MediaVisibility

@OptIn(ExperimentalCoilApi::class)
internal fun buildArtworkThumbnailRequest(
    originalUrl: String?,
    decision: DownloadDecision,
    currentUrl: () -> String?,
    onUrlChanged: (String?) -> Unit,
    retryMissingVideo: Boolean,
    profile: String?,
    saveMetadata: (String, NetworkQuality) -> Unit,
): ImageRequest {
    val visibility = MediaVisibility.current
    val owner = profile ?: getActiveProfile(appContext())
    val requestedUrl = currentUrl()
    val data = artworkRequestData(requestedUrl, owner)
    val cacheKey = ImageCacheFactory.requestCacheKey(requestedUrl, decision.quality, owner, data)
    return ImageRequest.Builder(appContext())
        .data(data)
        .diskCacheKey(cacheKey)
        .memoryCacheKey(cacheKey)
        .listener(
            onSuccess = { _, result ->
                if (!visibility.permitsMedia() || getActiveProfile(appContext()) != owner) return@listener
                if (result.dataSource != DataSource.MEMORY_CACHE) {
                    requestedUrl?.let(PlaylistThumbnailStore::save)
                }
                if (originalUrl != null && decision.useNetwork) {
                    saveMetadata(originalUrl, decision.quality)
                }
            },
            onError = { _, result ->
                if (!visibility.permitsMedia() || getActiveProfile(appContext()) != owner) return@listener
                val url = currentUrl()
                val id = url?.learnablePlaylistArtworkId()
                if (url != null && url != originalUrl && id != null) {
                    ImageCacheFactory.clearCacheForKey(url, decision.quality, invalidateColors = false)
                    PlaylistThumbnailStore.clear(id)
                    onUrlChanged(originalUrl)
                    return@listener
                }
                if (retryMissingVideo && result.throwable.message?.contains("404") == true &&
                    url?.contains("i.ytimg.com/vi/") == true) {
                    url.getNextYouTubeFallback()?.let(onUrlChanged)
                }
            },
        )
        .build()
}

@OptIn(ExperimentalCoilApi::class)
internal fun buildPainterArtworkRequest(
    requestedData: String?,
    cacheKey: String,
    decision: DownloadDecision,
    validUrl: String?,
    attemptedUrl: String?,
    decodeScope: PlayerArtworkDecodeScope?,
    isCurrentRequest: () -> Boolean,
    onFallback: (String) -> Unit,
    saveMetadata: (String, NetworkQuality) -> Unit,
): ImageRequest = ImageRequest.Builder(appContext())
        .data(requestedData)
        .diskCacheKey(cacheKey)
        .memoryCacheKey(cacheKey)
        .apply {
            if (decodeScope != null) {
                extras[PlayerArtworkDecodeScope.extra] = decodeScope
            }
        }
        .listener(
            onSuccess = { _, result ->
                if (!isCurrentRequest()) return@listener
                if (result.dataSource != DataSource.MEMORY_CACHE) {
                    attemptedUrl?.let(PlaylistThumbnailStore::save)
                }
                if (validUrl != null && decision.useNetwork) {
                    saveMetadata(validUrl, decision.quality)
                }
            },
            onError = { _, result ->
                if (!isCurrentRequest()) return@listener
                val next = nextPainterArtwork(attemptedUrl, validUrl, result)
                if (next != null) {
                    if (next == validUrl) {
                        ImageCacheFactory.clearCacheForKey(attemptedUrl, decision.quality, invalidateColors = false)
                        attemptedUrl?.learnablePlaylistArtworkId()?.let(PlaylistThumbnailStore::clear)
                    }
                    onFallback(next)
                }
            }
        )
        .build()
