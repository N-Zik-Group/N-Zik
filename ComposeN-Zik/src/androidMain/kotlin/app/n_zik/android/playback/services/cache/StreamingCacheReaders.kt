package app.n_zik.android.playback.services.cache

import java.io.Closeable
import java.io.IOException
import java.util.IdentityHashMap

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheKeyFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Pins an app reader's keys until its data source or file copy closes. */
@UnstableApi
internal object StreamingCacheReaders {
    private val lock = Any()
    private val readers = IdentityHashMap<Cache, MutableMap<String, Int>>()
    private val retirementPins = IdentityHashMap<Cache, MutableMap<String, Int>>()
    private val reservations = IdentityHashMap<Cache, MutableSet<String>>()
    private val releases = IdentityHashMap<Cache, MutableMap<String, CompletableDeferred<Unit>>>()

    fun acquire(cache: Cache, key: String): Closeable = acquire(cache, key, readers)

    /** Keeps a replaced download available between requests without blocking explicit cleanup. */
    fun pinUntilRetirement(cache: Cache, key: String): Closeable = acquire(cache, key, retirementPins)

    private fun acquire(cache: Cache, key: String, leases: IdentityHashMap<Cache, MutableMap<String, Int>>): Closeable {
        synchronized(lock) {
            if (reservations[cache]?.contains(key) == true) throw IOException("The cache entry is being cleaned")
            val keys = leases.getOrPut(cache) { mutableMapOf() }
            keys[key] = keys.getOrDefault(key, 0) + 1
        }
        return object : Closeable {
            private var closed = false

            override fun close() {
                val release = synchronized(lock) {
                    if (closed) return
                    closed = true
                    val keys = checkNotNull(leases[cache])
                    val remaining = keys.getValue(key) - 1
                    if (remaining == 0) keys.remove(key) else keys[key] = remaining
                    if (keys.isEmpty()) leases.remove(cache)
                    if (remaining == 0) takeRelease(cache, key) else null
                }
                release?.complete(Unit)
            }
        }
    }

    /** Reserves a replaced key only after active reads and remembered Bridge sources release it. */
    fun reserveRetiredIdle(cache: Cache, key: String): Closeable? = reserveRetiredIdle(cache, setOf(key))

    fun reserveRetiredIdle(cache: Cache, keys: Set<String>): Closeable? = synchronized(lock) {
        if (keys.any { retirementPins[cache]?.containsKey(it) == true }) null else reserveIdle(cache, keys)
    }

    fun isReading(cache: Cache, key: String): Boolean = synchronized(lock) { readers[cache]?.containsKey(key) == true }

    fun isReserved(cache: Cache, key: String?): Boolean = synchronized(lock) {
        val reserved = reservations[cache] ?: return@synchronized false
        if (key == null) reserved.isNotEmpty() else key in reserved
    }

    /** Holds the idle keys across asynchronous Media3 removal without holding a thread lock. */
    fun reserveIdle(cache: Cache, keys: Set<String>): Closeable? = synchronized(lock) {
        if (keys.any { reservations[cache]?.contains(it) == true || readers[cache]?.containsKey(it) == true }) {
            return@synchronized null
        }
        val reserved = reservations.getOrPut(cache) { mutableSetOf() }
        reserved.addAll(keys)
        var closed = false
        Closeable {
            val released = synchronized(lock) {
                if (closed) return@Closeable
                closed = true
                reserved.removeAll(keys)
                if (reserved.isEmpty()) reservations.remove(cache)
                if (releases.containsKey(cache)) keys.mapNotNull { takeRelease(cache, it) } else emptyList()
            }
            released.forEach { it.complete(Unit) }
        }
    }

    /** Waits for the exact key's reader or reservation without polling. */
    suspend fun reserveIdleWhenAvailable(cache: Cache, key: String, isCurrent: () -> Boolean): Closeable? {
        val keys = setOf(key)
        while (isCurrent()) {
            currentCoroutineContext().ensureActive()
            val released = synchronized(lock) {
                reserveIdle(cache, keys)?.let { return it }
                releases.getOrPut(cache) { mutableMapOf() }.getOrPut(key) { CompletableDeferred() }
            }
            released.await()
        }
        return null
    }

    private fun takeRelease(cache: Cache, key: String): CompletableDeferred<Unit>? {
        val keys = releases[cache] ?: return null
        val released = keys.remove(key)
        if (keys.isEmpty()) releases.remove(cache)
        return released
    }

    fun <T> ifIdle(cache: Cache, keys: Set<String>, action: () -> T): T? = synchronized(lock) {
        if (keys.any { readers[cache]?.containsKey(it) == true || reservations[cache]?.contains(it) == true }) null else action()
    }

    fun factory(cache: Cache, delegate: DataSource.Factory): DataSource.Factory = DataSource.Factory {
        val source = delegate.createDataSource()
        object : DataSource by source {
            private var lease: Closeable? = null

            override fun open(dataSpec: DataSpec): Long {
                check(lease == null)
                lease = acquire(cache, CacheKeyFactory.DEFAULT.buildCacheKey(dataSpec))
                return try {
                    source.open(dataSpec)
                } catch (failure: Throwable) {
                    try {
                        close()
                    } catch (closeFailure: Throwable) {
                        if (closeFailure !== failure) failure.addSuppressed(closeFailure)
                    }
                    throw failure
                }
            }

            override fun close() {
                val current = lease ?: return
                try {
                    source.close()
                } finally {
                    current.close()
                    lease = null
                }
            }
        }
    }
}
