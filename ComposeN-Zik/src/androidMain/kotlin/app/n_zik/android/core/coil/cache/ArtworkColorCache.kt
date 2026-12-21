package app.n_zik.android.core.coil.cache

import android.net.Uri
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

import app.n_zik.android.core.coil.artwork.ORIGINAL_SOURCE_SIZE
import app.n_zik.android.core.coil.artwork.signedRemoteArtworkSource
import app.n_zik.android.core.coil.artwork.thumbnail
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.metadata.cleanPrefix

/** Pixel eviction can precede the first palette request. Only the consumer knows the palette type. */
internal object ArtworkColorCache {
    val displayed = DisplayedArtworkRegistry()

    @Volatile
    private var repository: ArtworkColorRepository<*>? = null

    @Volatile
    var onClear: (() -> Unit)? = null

    @Synchronized
    fun <T : Any> createRepository(): ArtworkColorRepository<T> {
        check(repository == null)
        return ArtworkColorRepository<T>(NzikDispatchers.fireAndForget(NzikDispatchers.DATA)).also {
            repository = it
        }
    }

    fun invalidate() {
        repository?.invalidate()
        onClear?.invoke()
    }

    internal fun invalidateSources(uris: Set<String>, profile: String) {
        val sources = uris.mapNotNullTo(mutableSetOf()) { identity(it, profile) }
        if (sources.isEmpty()) return
        displayed.invalidateSources(profile) { identity(it, profile) in sources }
        repository?.invalidateSources(profile, sources)
    }

    /** Aliases share invalidation, while extraction still distinguishes crops and exact source URIs. */
    fun identity(url: String?, profile: String): String? {
        val cleaned = url?.let(::cleanPrefix)?.takeUnless { it.isBlank() || it == "null" } ?: return null
        val source = signedRemoteArtworkSource(cleaned, profile) ?: cleaned
        if (source.startsWith("file:", ignoreCase = true)) return Uri.parse(source).path ?: source
        val remote = source.toHttpUrlOrNull() ?: return source
        val path = remote.pathSegments
        if (remote.host == "i.ytimg.com" && path.size >= 3 &&
            path.first() in setOf("vi", "pl_c", "podcasts_artwork")
        ) return "https://i.ytimg.com/${path[0]}/${path[1]}"
        if (remote.host == "yt3.ggpht.com" || remote.host == "googleusercontent.com" ||
            remote.host.endsWith(".googleusercontent.com")
        ) return source.thumbnail(ORIGINAL_SOURCE_SIZE)
        return source
    }
}
