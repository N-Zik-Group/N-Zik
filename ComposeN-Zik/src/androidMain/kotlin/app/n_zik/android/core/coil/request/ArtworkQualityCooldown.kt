package app.n_zik.android.core.coil.request

import androidx.collection.LruCache
import app.n_zik.android.core.coil.ImageCacheFactory.DownloadDecision
import app.n_zik.android.core.coil.ImageCacheFactory.NetworkQuality

/** The displayed cover and prefetch share the pending request size until it resolves. */
internal class ArtworkQualityCooldown(private val durationMillis: Long) {
    private data class Attempt(val startedAt: Long, val quality: NetworkQuality)
    private val attempts = LruCache<String, Attempt>(512)
    private var generation = 0L

    fun decide(source: String, now: Long, cached: NetworkQuality?, available: () -> NetworkQuality): DownloadDecision {
        if (cached == NetworkQuality.HIGH) return DownloadDecision(false, cached)
        fun recentAttempt() = attempts.get(source)?.takeIf { now - it.startedAt < durationMillis }
        val probeGeneration = synchronized(attempts) { generation }
        val desired = recentAttempt()?.quality ?: available()
        // The network detector can make Binder calls. Only serialize the cache lookup and write.
        val quality = synchronized(attempts) {
            val recent = recentAttempt()
            val chosen = recent?.quality ?: desired
            if (probeGeneration == generation && recent == null && (cached == null || chosen > cached)) {
                attempts.put(source, Attempt(now, chosen))
            }
            maxOf(cached ?: NetworkQuality.LOW, chosen)
        }
        return DownloadDecision(cached == null || quality > cached, quality)
    }

    fun clear() = synchronized(attempts) {
        generation++
        attempts.evictAll()
    }
}
