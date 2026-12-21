package app.n_zik.android.core.coil.cache

import java.io.InputStream

import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.buffer

import app.n_zik.android.core.coil.ImageCacheFactory.NetworkQuality
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.artwork.getNextYouTubeFallback
import app.n_zik.android.core.coil.artwork.size
import app.n_zik.android.core.coil.artwork.thumbnail

/** Reads encoded cover bytes while the cache snapshot prevents eviction. */
internal suspend fun <T : Any> readCachedCover(url: String, read: suspend (InputStream) -> T?): T? {
    val cache = ImageCacheFactory.getDiskCache()
    val sources = coverSourceCandidates(url)
    val tried = mutableSetOf<String>()
    for (quality in NetworkQuality.entries.asReversed()) {
        for (source in sources) {
            val key = ImageCacheFactory.generateCacheKeySync(source, quality)
            if (!tried.add(key)) continue
            val snapshot = cache.openSnapshot(key) ?: continue
            snapshot.use {
                val result = cache.fileSystem.source(snapshot.data).buffer().inputStream().use { read(it) }
                if (result != null) return result
            }
        }
    }
    return null
}

/** Includes the original URL and the variants the artwork renderer can display. */
internal fun coverSourceCandidates(url: String): List<String> = buildList {
    add(url)
    val host = url.toHttpUrl().host
    if (host != "i.ytimg.com" && host != "yt3.ggpht.com" &&
        host != "googleusercontent.com" && !host.endsWith(".googleusercontent.com")
    ) return@buildList

    for (quality in NetworkQuality.entries.asReversed()) {
        generateSequence(url.thumbnail(quality.size)) { it.getNextYouTubeFallback() }.forEach {
            if (it !in this) add(it)
        }
    }
}
