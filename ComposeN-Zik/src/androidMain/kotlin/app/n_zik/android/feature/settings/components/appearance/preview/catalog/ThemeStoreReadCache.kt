package app.n_zik.android.feature.settings.components.appearance.preview.catalog

import java.util.concurrent.TimeUnit

import okhttp3.OkHttpClient
import okhttp3.Request

import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV1Path
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV2Path
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV3Path
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreSha256Pattern

private const val CatalogBase = "https://raw.githubusercontent.com/N-Zik-Group/N-Zik-Theme-Store/refs/heads/main/"

private data class CachedStoreFile(val bytes: ByteArray?, val loadedAt: Long)
private val storeReads = object : android.util.LruCache<String, CachedStoreFile>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: CachedStoreFile): Int =
        maxOf(64 * 1024, 256 + key.length * 2 + (value.bytes?.size ?: 0))
}
private val storeReadLocks = List(16) { Any() }
private const val StoreReadTtlMs = 5 * 60 * 1000L

internal fun expireThemeStoreIndex() {
    storeReads.remove(ThemeCatalogV1Path)
    storeReads.remove(ThemeCatalogV2Path)
    storeReads.remove(ThemeCatalogV3Path)
}

internal fun expireThemeStoreReviews(theme: StoreTheme) {
    storeReads.remove(theme.directory + "reviews.json")
}

internal fun expireThemeStoreReads() {
    storeReads.evictAll()
}

private val catalogClient = OkHttpClient.Builder()
    .followRedirects(false)
    .callTimeout(10, TimeUnit.SECONDS)
    .build()

internal class StoreFileNotFound : java.io.IOException()

internal fun fetchStoreFile(path: String, limit: Int): ByteArray =
    synchronized(storeReadLocks[(path.hashCode() and Int.MAX_VALUE) % storeReadLocks.size]) {
        val now = android.os.SystemClock.elapsedRealtime()
        storeReads.get(path)?.takeIf { now - it.loadedAt < StoreReadTtlMs }?.let {
            return@synchronized it.bytes?.also { bytes -> require(bytes.size <= limit) } ?: throw StoreFileNotFound()
        }
        val expectedHash = path.substringAfter("?sha=", "").takeIf { themeStoreSha256Pattern.matches(it) }
        try {
            fetchStoreFileFromNetwork(path, limit).also { bytes ->
                require(expectedHash == null || bytes.sha256() == expectedHash)
                storeReads.put(path, CachedStoreFile(bytes, android.os.SystemClock.elapsedRealtime()))
            }
        } catch (missing: StoreFileNotFound) {
            if (expectedHash == null) {
                storeReads.put(path, CachedStoreFile(null, android.os.SystemClock.elapsedRealtime()))
            }
            throw missing
        }
    }

private fun fetchStoreFileFromNetwork(path: String, limit: Int): ByteArray {
    val request = Request.Builder().url(CatalogBase + path)
        .header("Cache-Control", "no-cache")
        .build()
    return catalogClient.newCall(request).execute().use { response ->
        if (response.code == 404) throw StoreFileNotFound()
        check(response.isSuccessful) { "Theme Store HTTP ${response.code}" }
        checkNotNull(response.body).byteStream().use { it.readThemeBytes(limit) }
    }
}
