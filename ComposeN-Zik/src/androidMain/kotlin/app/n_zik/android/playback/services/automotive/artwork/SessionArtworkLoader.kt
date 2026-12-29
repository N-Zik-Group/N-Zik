package app.n_zik.android.playback.services.automotive.artwork

import java.io.File
import java.net.URI
import java.nio.file.Paths
import kotlin.math.roundToInt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.cropVideoThumbnailsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.playback.services.ArtworkContentProvider

/** Profile-owned bounded JPEG loading shared by metadata mapping and the artwork provider. */
object SessionArtworkLoader {
    private val artworkBytesCache = ArtworkBytesCache()

    suspend fun load(
        url: String?,
        cropOverride: Boolean? = null,
        requestProfile: String = getActiveProfile(appContext()),
    ): ByteArray? {
        val visibility = MediaVisibility.current
        if (visibility.hidden || url.isNullOrBlank()) return null
        val context = appContext()
        val generation = profileStorageIdentity(context, requestProfile)?.generation ?: return null
        val source = ArtworkContentProvider.bindLocalRequestUri(context, requestProfile, Uri.parse(url)) ?: return null
        return withContext(NzikDispatchers.DATA) {
            if (visibility.permitsMedia()) loadOwned(source.toString(), cropOverride, requestProfile, generation) else null
        }?.takeIf { visibility.permitsMedia() }
    }

    private suspend fun loadOwned(url: String, cropOverride: Boolean?, profile: String, generation: String): ByteArray? {
        val file = localArtworkFile(url)
        val context = appContext()
        if (!ownsArtwork(context, profile, generation)) return null
        val revision = ImageCacheFactory.artworkSourceRevision(url, profile)
        val square = cropOverride ?: context.preferences.getBoolean(cropVideoThumbnailsKey, true)
        val cacheOnly = !NetworkQualityHelper.isNetworkConnected(context)
        val contentKey = "$profile|$generation|$revision|$square|${file?.absolutePath ?: url}|${file?.lastModified()}|${file?.length()}"
        val highKey = "$contentKey|HIGH"
        fun stillCurrent() = ownsArtwork(context, profile, generation) && revision == ImageCacheFactory.artworkSourceRevision(url, profile)
        if (cacheOnly) artworkBytesCache.get(highKey)?.let { cached ->
            return cached.takeIf { stillCurrent() }
        }
        val key = if (cacheOnly && file == null) "$contentKey|offline" else highKey
        if (file != null && !file.exists()) return null
        return artworkBytesCache.getOrLoad(key) {
            try {
                val bytes = decodeArtwork(context, file, url, square, cacheOnly, profile) ?: return@getOrLoad null
                if (!stillCurrent()) return@getOrLoad null
                bytes
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Timber.tag("AutoArtwork").w(exception, "Could not decode session artwork")
                null
            }
        }.takeIf { stillCurrent() }
    }

    private fun localArtworkFile(url: String): File? =
        if (url.startsWith("file:") || url.startsWith("/")) resolveArtworkFile(url, url.removePrefix("file://")) else null

    private fun ownsArtwork(context: Context, profile: String, generation: String): Boolean =
        !MediaVisibility.hidden && profile == getActiveProfile(context) &&
            generation == profileStorageIdentity(context, profile)?.generation

    private suspend fun decodeArtwork(
        context: Context,
        file: File?,
        url: String,
        square: Boolean,
        cacheOnly: Boolean,
        profile: String,
    ): ByteArray? {
        return when {
            file != null -> runInterruptible(NzikDispatchers.DATA) {
                encodeOwnedArtwork(square = square) { ArtworkBitmapDecoder.file(file) }
            }
            url.startsWith("content://") -> runInterruptible(NzikDispatchers.DATA) {
                encodeOwnedArtwork(square = square) {
                    ArtworkBitmapDecoder.decode { context.contentResolver.openInputStream(Uri.parse(url)) }
                }
            }
            else -> loadRemoteArtwork(url, square, cacheOnly, profile)
        }
    }

    private suspend fun loadRemoteArtwork(
        url: String,
        square: Boolean,
        cacheOnly: Boolean,
        profile: String,
    ): ByteArray? {
        val qualities = if (cacheOnly) listOf(ImageCacheFactory.NetworkQuality.HIGH,
            ImageCacheFactory.NetworkQuality.MEDIUM, ImageCacheFactory.NetworkQuality.LOW)
        else listOf(ImageCacheFactory.NetworkQuality.HIGH)
        var borrowed: Bitmap? = null
        for (quality in qualities) {
            borrowed = ImageCacheFactory.loadBitmap(url, requestSize = 512, qualityOverride = quality,
                cacheOnly = cacheOnly, cropToSquare = square, cacheDecodedBitmap = false, profile = profile)
            if (borrowed != null) break
        }
        return borrowed?.let { bitmap ->
            runInterruptible(NzikDispatchers.DATA) {
                encodeOwnedArtwork {
                    boundedOwnedCopy(bitmap, square)
                }
            }
        }
    }

    /** Draws directly into an owned bounded target, preserving the borrowed source and crop resolution. */
    internal fun boundedOwnedCopy(source: Bitmap, square: Boolean): Bitmap {
        val side = minOf(source.width, source.height)
        val sourceRect = if (square) Rect((source.width - side) / 2, (source.height - side) / 2,
            (source.width + side) / 2, (source.height + side) / 2)
        else Rect(0, 0, source.width, source.height)
        val scale = minOf(1.0, ArtworkBitmapDecoder.MAX_SIDE.toDouble() / maxOf(sourceRect.width(), sourceRect.height()))
        val target = Bitmap.createBitmap((sourceRect.width() * scale).roundToInt().coerceAtLeast(1),
            (sourceRect.height() * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        try {
            Canvas(target).drawBitmap(source, sourceRect, Rect(0, 0, target.width, target.height), Paint(Paint.FILTER_BITMAP_FLAG))
            return target
        } catch (error: Throwable) {
            target.recycle()
            throw error
        }
    }

    // Ownership stays inside one interruptible block: prompt cancellation may discard its
    // return value, so only encoded bytes may cross that suspension boundary.
    private fun encodeOwnedArtwork(square: Boolean = false, decode: () -> Bitmap?): ByteArray? {
        val bitmap = decode() ?: return null
        return try {
            ArtworkBitmapDecoder.jpeg(bitmap, square)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

}

// Java URI resolution also preserves Windows drive paths in host-side tests.
internal fun resolveArtworkFile(url: String, barePath: String): File =
    try {
        Paths.get(URI(url)).toFile()
    } catch (_: Exception) {
        File(barePath)
    }
