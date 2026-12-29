package app.n_zik.android.core.coil.request

import java.io.IOException
import coil3.annotation.ExperimentalCoilApi
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.size.Scale
import kotlinx.coroutines.withContext
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.ImageCacheFactory.artworkColorSource
import app.n_zik.android.core.coil.ImageCacheFactory.artworkFileRevision
import app.n_zik.android.core.coil.ImageCacheFactory.getDownloadDecision
import app.n_zik.android.core.coil.ImageCacheFactory.isCurrentArtworkSource
import app.n_zik.android.core.coil.ImageCacheFactory.requestCacheKey
import app.n_zik.android.core.coil.cache.ArtworkSource
import app.n_zik.android.core.coil.cache.artworkRequestData
import app.n_zik.android.core.coil.artwork.getNextYouTubeFallback
import app.n_zik.android.core.coil.isFileArtwork
import app.n_zik.android.core.coil.painter.PlayerArtworkDecodeScope
import app.n_zik.android.core.coil.artwork.size
import app.n_zik.android.core.coil.artwork.thumbnail
import app.n_zik.android.core.coil.withFileRevision
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.MediaVisibilitySnapshot

internal enum class ArtworkPreloadResult { FINISHED, INTERRUPTED, RETRY }

@OptIn(ExperimentalCoilApi::class)
internal fun artworkFailureResult(error: Throwable): ArtworkPreloadResult {
    val retry = when (error) {
        is HttpException -> error.response.code.let { it == 408 || it == 429 || it in 500..599 }
        else -> error is IOException
    }
    return if (retry) ArtworkPreloadResult.RETRY else ArtworkPreloadResult.FINISHED
}

@OptIn(ExperimentalCoilApi::class)
internal suspend fun preloadArtwork(
    thumbnailUrl: String?,
    playerDisplayEdge: Int?,
    load: suspend (ImageRequest) -> ImageResult,
    saveMetadata: (String, ImageCacheFactory.NetworkQuality) -> Unit,
    eligible: () -> Boolean,
): ArtworkPreloadResult {
    val visibility = MediaVisibility.current
    if (visibility.hidden) return ArtworkPreloadResult.FINISHED
    val source = artworkColorSource(thumbnailUrl, getActiveProfile(appContext())) ?: return ArtworkPreloadResult.FINISHED
    val fileRevision = if (isFileArtwork(source.uri)) withContext(NzikDispatchers.DATA) {
        artworkFileRevision(source.uri)
    } else ""
    val decision = getDownloadDecision(source.uri)
    val finalUrl = source.uri.thumbnail(decision.sourceSize)
    val decodeScope = playerDisplayEdge?.let { PlayerArtworkDecodeScope(source.profile, ImageCacheFactory.artworkCacheEpoch.value) }

    if (finalUrl == null) return ArtworkPreloadResult.FINISHED
    return ArtworkPreload(
        visibility, source, decision, fileRevision, decodeScope, playerDisplayEdge, load, saveMetadata, eligible,
    ).executeWithFallback(finalUrl)
}

@OptIn(ExperimentalCoilApi::class)
private class ArtworkPreload(
    private val visibility: MediaVisibilitySnapshot,
    private val source: ArtworkSource,
    private val decision: ImageCacheFactory.DownloadDecision,
    private val fileRevision: String,
    private val decodeScope: PlayerArtworkDecodeScope?,
    private val playerDisplayEdge: Int?,
    private val load: suspend (ImageRequest) -> ImageResult,
    private val saveMetadata: (String, ImageCacheFactory.NetworkQuality) -> Unit,
    private val eligible: () -> Boolean,
) {
    suspend fun executeWithFallback(url: String): ArtworkPreloadResult {
        if (!visibility.permitsMedia()) return ArtworkPreloadResult.FINISHED
        if (!eligible()) return ArtworkPreloadResult.INTERRUPTED
        if (getActiveProfile(appContext()) != source.profile || !isCurrentArtworkSource(source)) {
            return ArtworkPreloadResult.FINISHED
        }
        val request = buildRequest(url) ?: return ArtworkPreloadResult.FINISHED
        val result = try {
            load(request)
        } catch (failure: IOException) {
            return artworkFailureResult(failure)
        }
        if (!visibility.permitsMedia()) return ArtworkPreloadResult.FINISHED
        if (!eligible()) return ArtworkPreloadResult.INTERRUPTED
        if (!isCurrentArtworkSource(source) || getActiveProfile(appContext()) != source.profile) {
            return ArtworkPreloadResult.FINISHED
        }
        if (result is SuccessResult && decision.useNetwork) saveMetadata(source.uri, decision.quality)
        return if (result is ErrorResult) handleError(url, result.throwable) else ArtworkPreloadResult.FINISHED
    }

    private fun buildRequest(url: String): ImageRequest? {
        val data = artworkRequestData(url, source.profile) ?: return null
        val cacheKey = requestCacheKey(url, decision.quality, source.profile, data).withFileRevision(fileRevision)
        return ImageRequest.Builder(appContext())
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
    }

    private suspend fun handleError(url: String, error: Throwable): ArtworkPreloadResult {
        if ((error as? HttpException)?.response?.code == 404 || error.message?.contains("404") == true) {
            val fallback = url.getNextYouTubeFallback() ?: return ArtworkPreloadResult.FINISHED
            return executeWithFallback(fallback)
        }
        return artworkFailureResult(error)
    }
}
