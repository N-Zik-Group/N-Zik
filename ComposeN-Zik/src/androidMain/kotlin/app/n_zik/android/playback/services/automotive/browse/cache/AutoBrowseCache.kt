package app.n_zik.android.playback.services.automotive.browse.cache

import android.os.SystemClock
import androidx.media3.common.MediaItem

class AutoBrowseCache internal constructor(private val nowMillis: () -> Long) {
    constructor() : this(SystemClock::elapsedRealtime)

    private val cache = LinkedHashMap<String, CacheEntry>()
    private val ttlMillis = 30_000L

    private data class CacheEntry(
        val items: List<MediaItem>,
        val timestamp: Long
    )

    // Writes move the key to the end. Stop at the first unexpired entry.
    private fun evictExpired(now: Long) {
        val iterator = cache.values.iterator()
        while (iterator.hasNext()) {
            if (now - iterator.next().timestamp <= ttlMillis) break
            iterator.remove()
        }
    }

    @Synchronized
    fun get(key: String): List<MediaItem>? {
        evictExpired(nowMillis())
        return cache[key]?.items
    }

    @Synchronized
    fun put(key: String, items: List<MediaItem>) {
        val now = nowMillis()
        evictExpired(now)
        cache.remove(key)
        cache[key] = CacheEntry(items, now)
    }

    @Synchronized
    internal fun refreshArtwork(refresh: (List<MediaItem>) -> List<MediaItem>) {
        evictExpired(nowMillis())
        cache.replaceAll { _, entry ->
            val updated = refresh(entry.items)
            if (updated === entry.items) entry else entry.copy(items = updated)
        }
    }

    @Synchronized
    fun clear() {
        cache.clear()
    }
}
