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
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.ImageCacheFactory.NetworkQuality
import app.n_zik.android.core.coil.cache.ProfileArtworkCache
import app.n_zik.android.core.coil.cache.artworkRequestData
import app.n_zik.android.core.coil.artwork.getNextYouTubeFallback
import app.n_zik.android.core.coil.isFileArtwork
import app.n_zik.android.core.coil.artwork.learnablePlaylistArtworkId
import app.n_zik.android.core.coil.artwork.size
import app.n_zik.android.core.coil.artwork.thumbnail
import app.n_zik.android.core.coil.withFileRevision
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.MediaVisibility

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
    var currentUrl = url.thumbnail(decision.sourceSize)
    val fileRevision = if (isFileArtwork(url)) withContext(NzikDispatchers.DATA) {
        artworkFileRevision(url)
    } else ""
    var lastError: String? = null

    while (currentUrl != null) {
        if (!visibility.permitsMedia() || getActiveProfile(appContext()) != owner) return null
        val data = artworkRequestData(currentUrl, owner) ?: return null
        val isLocalFile = isFileArtwork(currentUrl)

        val cacheKey = requestCacheKey(currentUrl, decision.quality, owner, data).withFileRevision(fileRevision)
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

        val request = requestBuilder.build()

        val result = LOADER.execute(request)
        if (!visibility.permitsMedia() || getActiveProfile(appContext()) != owner) return null
        if (result.image != null) {
            val dataSource = (result as? SuccessResult)?.dataSource

            if (!cacheOnly && dataSource != null && dataSource != DataSource.MEMORY_CACHE) {
                PlaylistThumbnailStore.save(currentUrl)
            }
            if (!cacheOnly && decision.useNetwork) {
                ProfileArtworkCache.CacheMetadataStore.save(url, decision.quality)
            }
            return result.image?.toBitmap() ?: run {
                Timber.tag("ImageCacheFactory").w("Null bitmap for image result")
                return null
            }
        }

        lastError = (result as? ErrorResult)?.throwable?.message ?: appTextResources().getString(R.string.image_error_unknown)

        // Un-swap fallback for loadBitmap
        val id = currentUrl.learnablePlaylistArtworkId()
        if (currentUrl != url && id != null) {

            if (!cacheOnly) {
                clearCacheForKey(currentUrl, decision.quality, invalidateColors = false)
                PlaylistThumbnailStore.clear(id)
            }
            currentUrl = url
            continue
        }

        if (lastError.contains("404") && currentUrl.contains("i.ytimg.com/vi/")) {
            val fallback = currentUrl.getNextYouTubeFallback()
            if (fallback != null) {

                currentUrl = fallback
                continue
            }
        }
        break
    }

    return null
}
