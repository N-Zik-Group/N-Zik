package app.n_zik.android.core.coil.cache

import java.security.MessageDigest
import android.net.Uri
import androidx.collection.LruCache
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.ImageCacheFactory.NetworkQuality
import app.n_zik.android.core.coil.ProfileArtworkCache
import app.n_zik.android.core.coil.isYouTubeHighRes
import app.n_zik.android.core.coil.learnablePlaylistArtworkId
import app.n_zik.android.core.coil.size
import app.n_zik.android.core.metadata.cleanPrefix
import app.n_zik.android.core.profiles.getActiveProfile
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions

internal class ArtworkCacheKeys {
    private val cacheKeyMap = LruCache<String, String>(4096)

    fun evictAll() = cacheKeyMap.evictAll()

    fun generateArtworkCacheKey(
        url: String?,
        quality: NetworkQuality,
        requestedProfile: String?,
        scopedUrl: String? = null,
    ): String {
        if (url.isNullOrBlank()) return "empty"
        val profile = if (isContentArtwork(url)) requestedProfile ?: getActiveProfile(appContext()) else null
        val data = scopedUrl ?: profile?.let { artworkRequestData(url, it) } ?: url
        val baseKey = artworkBaseKey(data, quality)
        return when {
            ImageCacheFactory.isLocalArtworkSource(url) -> {
                val clean = cleanPrefix(url)
                val source = profile?.let { ImageCacheFactory.currentArtworkSource(clean, it) }
                val ownerKey = profile?.let { "$baseKey-profile-${Uri.encode(it)}" } ?: baseKey
                if (source?.signedRemote == true) "$ownerKey-provider-${source.remoteRevision}"
                else "$ownerKey-local-${ArtworkRevisions.current(clean, profile)}"
            }
            isRemoteArtworkSource(url) -> ProfileArtworkCache.diskRevisions.key(baseKey)
            else -> baseKey
        }
    }

    fun artworkBaseKey(url: String, quality: NetworkQuality): String {
        val id = url.learnablePlaylistArtworkId()
        if (id != null) {
            val resSuffix = if (url.isYouTubeHighRes()) "HIGH" else "LOW"
            return "playlist_${id}_$resSuffix"
        }

        val cacheKey = "${url}_${quality.size}"
        cacheKeyMap.get(cacheKey)?.let { return it }
        return run {
            try {
                val md = MessageDigest.getInstance("MD5")
                val digest = md.digest(url.toByteArray())
                digest.fold("") { str, it -> str + "%02x".format(it) }
            } catch (e: Exception) { "${url.hashCode()}_${quality.size}" }
        }.also { cacheKeyMap.put(cacheKey, it) }
    }
}

internal fun isContentArtwork(url: String?): Boolean =
    url?.let(::cleanPrefix)?.startsWith("content:", ignoreCase = true) == true

internal fun artworkRequestData(url: String?, profile: String): String? =
    if (url == null || !isContentArtwork(url)) url
    else ArtworkContentProvider.bindLocalRequestUri(appContext(), profile, Uri.parse(cleanPrefix(url)))?.toString()

internal fun isRemoteArtworkSource(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
