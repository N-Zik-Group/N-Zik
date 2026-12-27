package app.n_zik.android.feature.player.components.artwork

import java.util.WeakHashMap

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.cache.ArtworkColorCache
import app.n_zik.android.core.coil.cache.ArtworkColorIdentity
import app.n_zik.android.core.coil.cache.ArtworkColorKey
import app.n_zik.android.core.coil.cache.ArtworkColorObservation
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.MediaVisibility

/** Process-shared extraction keyed by the effective source and its freshness. */
object SharedArtworkColors {
    private val repository = ArtworkColorCache.createRepository<ArtworkColorSnapshot>()
    val generation: StateFlow<Long> = repository.generation
    private val bitmapIds = WeakHashMap<Bitmap, Long>()
    private var nextBitmapId = 0L

    fun invalidate(uri: String? = null) {
        if (uri != null) {
            ArtworkColorCache.invalidateSources(setOf(uri), getActiveProfile(appContext()))
            return
        }
        ArtworkColorCache.invalidate()
    }

    internal fun observe(uri: String?, profile: String): ArtworkColorObservation? =
        ImageCacheFactory.artworkColorIdentity(uri, profile)?.let { repository.observe(ArtworkColorIdentity(profile, it)) }

    suspend fun load(
        context: Context,
        uri: String?,
        revision: String? = null,
        bitmap: Bitmap? = null,
        profile: String = getActiveProfile(context),
    ): ArtworkColorSnapshot? = withContext(NzikDispatchers.DATA) {
        val visibility = MediaVisibility.current
        if (visibility.hidden) return@withContext null
        fun requireCurrentProfile() {
            if (!visibility.permitsMedia()) throw CancellationException("Media visibility changed")
            if (getActiveProfile(context) != profile) throw CancellationException("Artwork profile changed")
        }
        requireCurrentProfile()
        if (uri.isNullOrBlank() || uri == "null") {
            return@withContext bitmap?.let { fromBitmap(it, profile) }.also { requireCurrentProfile() }
        }
        val cacheGeneration = generation.value
        val observation = observe(uri, profile) ?: return@withContext null
        val sourceRevision = observation.revision.value
        val source = ImageCacheFactory.artworkColorSource(uri, profile) ?: return@withContext null
        val fileRevision = ImageCacheFactory.artworkFileRevision(source.uri)
        val key = ArtworkColorKey(profile, source.uri,
            "${source.localRevision}:${source.remoteRevision}:$fileRevision:${revision.orEmpty()}", cacheGeneration,
            observation.identity.source)
        val quality = ImageCacheFactory.NetworkQuality.HIGH
        fun requireCurrentArtwork() {
            requireCurrentProfile()
            if (cacheGeneration != generation.value || observation.revision.value != sourceRevision ||
                !ImageCacheFactory.isCurrentArtworkSource(source) ||
                ImageCacheFactory.artworkFileRevision(source.uri) != fileRevision
            ) throw CancellationException("Artwork changed during extraction")
        }
        requireCurrentArtwork()
        val colors = repository.load(key) {
            val current = ArtworkColorCache.displayed.await(source, fileRevision)?.takeUnless {
                it.isRecycled || it.config == Bitmap.Config.ALPHA_8
            }
            requireCurrentArtwork()
            val image = if (current != null) {
                Timber.tag("ArtworkColors").d("Analyze displayed artwork")
                current
            } else {
                Timber.tag("ArtworkColors").d("Decode canonical artwork")
                ImageCacheFactory.loadBitmap(source.uri, allowHardware = false,
                    qualityOverride = quality, requestSize = quality.size, cacheDecodedBitmap = false, profile = profile)
            }
            image?.takeUnless { it.isRecycled || it.config == Bitmap.Config.ALPHA_8 }?.let { analyzeArtworkColors(it) }
                .also { requireCurrentArtwork() }
        }
        requireCurrentArtwork()
        colors
    }

    /** Compatibility for genuinely URI-less bitmaps; distinct decodes cannot share this identity. */
    suspend fun fromBitmap(bitmap: Bitmap, profile: String = "bitmap"): ArtworkColorSnapshot? {
        if (MediaVisibility.hidden || bitmap.isRecycled) return null
        val identity = synchronized(bitmapIds) { bitmapIds.getOrPut(bitmap) { ++nextBitmapId } }
        val key = ArtworkColorKey(profile, "bitmap:$identity",
            "${bitmap.generationId}:${bitmap.width}:${bitmap.height}", generation.value)
        return repository.load(key) { analyzeArtworkColors(bitmap) }
    }
}
