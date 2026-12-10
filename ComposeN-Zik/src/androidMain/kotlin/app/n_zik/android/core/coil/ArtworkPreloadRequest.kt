package app.n_zik.android.core.coil

import coil3.annotation.ExperimentalCoilApi
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.size.Scale
import kotlinx.coroutines.withContext

import app.n_zik.android.appContext
import app.n_zik.android.core.coil.ImageCacheFactory.artworkColorSource
import app.n_zik.android.core.coil.ImageCacheFactory.artworkFileRevision
import app.n_zik.android.core.coil.ImageCacheFactory.getDownloadDecision
import app.n_zik.android.core.coil.ImageCacheFactory.isCurrentArtworkSource
import app.n_zik.android.core.coil.ImageCacheFactory.requestCacheKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getActiveProfile

@OptIn(ExperimentalCoilApi::class)
internal suspend fun preloadArtwork(
    thumbnailUrl: String?,
    playerDisplayEdge: Int?,
    load: suspend (ImageRequest) -> ImageResult,
    saveMetadata: (String, ImageCacheFactory.NetworkQuality) -> Unit,
) {
    val source = artworkColorSource(thumbnailUrl, getActiveProfile(appContext())) ?: return
    val fileRevision = if (isFileArtwork(source.uri)) withContext(NzikDispatchers.DATA) {
        artworkFileRevision(source.uri)
    } else ""
    val decision = getDownloadDecision(source.uri)
    val finalUrl = source.uri.thumbnail(decision.sourceSize)
    val decodeScope = playerDisplayEdge?.let { PlayerArtworkDecodeScope(source.profile, ImageCacheFactory.artworkCacheEpoch.value) }

    suspend fun executeWithFallback(url: String) {
        if (getActiveProfile(appContext()) != source.profile || !isCurrentArtworkSource(source)) return
        val data = artworkRequestData(url, source.profile) ?: return
        val cacheKey = requestCacheKey(url, decision.quality, source.profile, data).withFileRevision(fileRevision)
        val request = ImageRequest.Builder(appContext())
            .data(data)
            .apply {
                if (isFileArtwork(url) || decision.original) {
                    val edge = playerDisplayEdge ?: 1000
                    size(edge, edge)
                }
                if (playerDisplayEdge != null) {
                    scale(Scale.FILL)
                    precision(Precision.INEXACT)
                }
                if (decodeScope != null) extras[PlayerArtworkDecodeScope.extra] = decodeScope
            }
            .diskCacheKey(cacheKey)
            .memoryCacheKey(cacheKey)
            .build()

        val result = load(request)
        if (!isCurrentArtworkSource(source) || getActiveProfile(appContext()) != source.profile) return
        if (result is SuccessResult) {
            if (decision.useNetwork) {
                saveMetadata(source.uri, decision.quality)
            }
        } else if (result is ErrorResult) {
            val errorMsg = result.throwable.message ?: ""
            if (errorMsg.contains("404") && url.contains("i.ytimg.com/vi/")) {
                val fallback = url.getNextYouTubeFallback()
                if (fallback != null) {
                    executeWithFallback(fallback)
                }
            }
        }
    }

    if (finalUrl != null) executeWithFallback(finalUrl)
}
