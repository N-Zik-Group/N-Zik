package app.n_zik.android.core.coil.request

import android.graphics.Bitmap
import coil3.decode.DataSource
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.ImageCacheFactory.NetworkQuality
import app.n_zik.android.core.coil.artwork.getNextYouTubeFallback
import app.n_zik.android.core.coil.artwork.learnablePlaylistArtworkId
import app.n_zik.android.core.coil.artwork.thumbnail
import app.n_zik.android.core.coil.cache.ProfileArtworkCache
import app.n_zik.android.core.coil.cache.artworkRequestData
import app.n_zik.android.core.coil.isFileArtwork
import app.n_zik.android.core.coil.withFileRevision
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.MediaVisibilitySnapshot

internal suspend fun ImageCacheFactory.loadArtworkBitmap(
    url: String?,
    allowHardware: Boolean,
    requestSize: Int?,
    qualityOverride: NetworkQuality?,
    cacheOnly: Boolean,
    cropToSquare: Boolean,
    cacheDecodedBitmap: Boolean,
    profile: String?,
): Bitmap? {
    require(requestSize == null || requestSize > 0)
    val visibility = MediaVisibility.current
    if (visibility.hidden || url.isNullOrBlank() || url == "null") {
        return null
    }

    val owner = profile ?: getActiveProfile(appContext())
    val defaultDecision = getDownloadDecision(url)
    val decision = qualityOverride?.let { quality ->
        defaultDecision.copy(
            quality = quality,
            original = false,
            useNetwork = defaultDecision.useNetwork || quality.ordinal > defaultDecision.quality.ordinal,
        )
    } ?: defaultDecision
    val currentUrl = url.thumbnail(decision.sourceSize)
    val fileRevision = if (isFileArtwork(url)) withContext(NzikDispatchers.DATA) {
        artworkFileRevision(url)
    } else ""
    val options = ArtworkBitmapOptions(
        allowHardware, requestSize, cacheOnly, cropToSquare, cacheDecodedBitmap, owner, decision, fileRevision,
    )
    return options.load(url, currentUrl, visibility)
}

internal fun nextArtworkAttempt(
    attempted: String,
    original: String,
    error: String,
    forgetPlaylist: (String) -> Unit,
): String? {
    val id = attempted.learnablePlaylistArtworkId()
    if (attempted != original && id != null) {
        forgetPlaylist(id)
        return original
    }
    return if (error.contains("404")) attempted.getNextYouTubeFallback() else null
}

private class ArtworkBitmapOptions(
    private val allowHardware: Boolean,
    private val requestSize: Int?,
    private val cacheOnly: Boolean,
    private val cropToSquare: Boolean,
    private val cacheDecodedBitmap: Boolean,
    private val owner: String,
    private val decision: ImageCacheFactory.DownloadDecision,
    private val fileRevision: String,
) {
    suspend fun load(url: String, initialUrl: String?, visibility: MediaVisibilitySnapshot): Bitmap? {
        var currentUrl = initialUrl
        while (currentUrl != null) {
            if (!visibility.permitsMedia() || getActiveProfile(appContext()) != owner) return null
            val request = build(currentUrl) ?: return null
            val result = ImageCacheFactory.LOADER.execute(request)
            if (!visibility.permitsMedia() || getActiveProfile(appContext()) != owner) return null
            if (result.image != null) {
                recordSource(url, currentUrl, (result as? SuccessResult)?.dataSource)
                return result.image?.toBitmap() ?: run {
                    Timber.tag("ImageCacheFactory").w("Null bitmap for image result")
                    null
                }
            }
            val error = (result as? ErrorResult)?.throwable?.message ?: appTextResources().getString(R.string.image_error_unknown)
            val attempted = currentUrl
            currentUrl = nextArtworkAttempt(attempted, url, error) { id ->
                if (!cacheOnly) {
                    ImageCacheFactory.clearCacheForKey(attempted, decision.quality, invalidateColors = false)
                    ImageCacheFactory.PlaylistThumbnailStore.clear(id)
                }
            }
        }
        return null
    }

    fun build(currentUrl: String): ImageRequest? {
        val data = artworkRequestData(currentUrl, owner) ?: return null
        val isLocalFile = isFileArtwork(currentUrl)

        val cacheKey = ImageCacheFactory.requestCacheKey(currentUrl, decision.quality, owner, data).withFileRevision(fileRevision)
        val requestBuilder = ImageRequest.Builder(appContext())
            .data(data)
            .diskCacheKey(cacheKey)
            .memoryCacheKey(cacheKey)
            .allowHardware(allowHardware)
            .networkCachePolicy(if (cacheOnly) CachePolicy.DISABLED else CachePolicy.ENABLED)
            .scale(if (cropToSquare) Scale.FILL else Scale.FIT)

        if (!cacheDecodedBitmap) {
            requestBuilder.memoryCachePolicy(CachePolicy.READ_ONLY).precision(Precision.INEXACT)
        }

        val boundedSize = requestSize ?: 1000.takeIf { isLocalFile || decision.original }
        if (boundedSize != null) {
            requestBuilder.size(boundedSize, boundedSize)
        }
        return requestBuilder.build()
    }

    fun recordSource(url: String, currentUrl: String, dataSource: DataSource?) {
        if (!cacheOnly && dataSource != null && dataSource != DataSource.MEMORY_CACHE) {
            ImageCacheFactory.PlaylistThumbnailStore.save(currentUrl)
        }
        if (!cacheOnly && decision.useNetwork) {
            ProfileArtworkCache.CacheMetadataStore.save(url, decision.quality)
        }
    }
}
