package app.n_zik.android.playback.services.cache

import java.io.IOException
import java.lang.ref.WeakReference
import java.util.IdentityHashMap
import java.util.WeakHashMap

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import timber.log.Timber

import app.n_zik.android.playback.services.sabr.DigestUse
import app.n_zik.android.playback.services.sabr.SabrIntegrity
import app.n_zik.android.playback.services.streaming.probeCacheEntry
import app.n_zik.android.playback.services.streaming.streamingRendition
import app.n_zik.android.data.profiles.storage.ReadOnlyProfileCache
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Publishes a fresh revision even when two mutations leave the same byte total. */
@UnstableApi
internal class StreamingCacheChanges {
    data class Snapshot(val bytes: Long, val revision: Long)

    private val verificationPermit = Semaphore(1)
    private val checking = mutableSetOf<String>()
    private val pending = Channel<Unit>(Channel.CONFLATED)
    private val origins = IdentityHashMap<CacheSpan, CacheSpan>()
    private val snapshots = MutableStateFlow<Snapshot?>(null)
    private var observation: Job? = null
    private var cleanupScope: CoroutineScope? = null
    val state = snapshots.asStateFlow()

    fun observe(cache: Cache, scope: CoroutineScope) {
        val job = scope.launch(NzikDispatchers.DATA) {
            var revision = 0L
            pending.trySend(Unit)
            while (pending.receiveCatching().isSuccess) {
                if (revision != 0L) delay(COALESCE_MS)
                pending.tryReceive()
                synchronized(cache) {
                    if (!isActive) return@launch
                    snapshots.value = Snapshot(cache.cacheSpace, revision++)
                }
            }
        }
        synchronized(cache) {
            observation = job
            cleanupScope = CoroutineScope(scope.coroutineContext + NzikDispatchers.DATA + job)
            integrity(cache).observer = WeakReference(this)
        }
    }

    /** Detaches callbacks under the cache monitor before the owning player releases it. */
    fun close() {
        cleanupScope = null
        observation?.cancel()
        observation = null
        pending.cancel()
        checking.clear()
        origins.clear()
        snapshots.value = null
    }

    /** Returns the span's original instance while the caller holds the cache monitor. */
    fun originOf(span: CacheSpan): CacheSpan? = origins[span]

    fun evictor(delegate: CacheEvictor): CacheEvictor = object : CacheEvictor by delegate {
        override fun onSpanAdded(cache: Cache, span: CacheSpan) {
            SabrIntegrity.invalidate(cache, span.key)
            origins[span] = span
            delegate.onSpanAdded(cache, span)
            pending.trySend(Unit)
        }

        override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
            SabrIntegrity.invalidate(cache, span.key)
            integrity(cache).rejected.remove(span.key)
            origins.remove(span)
            delegate.onSpanRemoved(cache, span)
            pending.trySend(Unit)
        }

        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
            origins[newSpan] = origins.remove(oldSpan) ?: oldSpan
            delegate.onSpanTouched(cache, oldSpan, newSpan)
        }
    }

    private fun retireRejected(cache: Cache, key: String, rejected: Rejection) {
        pending.trySend(Unit)
        if (cache is ReadOnlyProfileCache) return
        cleanupScope?.launch {
            try {
                StreamingCacheReaders.reserveIdleWhenAvailable(cache, key) { isActive }?.use {
                    if (rejected.guard.confirm?.invoke(cache, key) == false) return@use
                    synchronized(cache) {
                        if (isActive && integrity(cache).rejected[key] === rejected &&
                            cache.streamingRendition(key)?.identity == rejected.identity &&
                            rejected.matches(cache, key)
                        ) cache.removeResource(key)
                    }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: IOException) {
                Timber.tag("StreamingCacheChanges").w("Unable to retire rejected audio")
            } catch (failure: IllegalStateException) {
                Timber.tag("StreamingCacheChanges").d("Cache closed before rejected audio could be retired")
            }
        }
    }

    private class Integrity {
        var observer: WeakReference<StreamingCacheChanges>? = null
        val rejected = mutableMapOf<String, Rejection>()
    }

    private class Rejection(val identity: String?, val spans: List<CacheSpan>, val guard: SabrIntegrity.RejectionGuard) {
        fun matches(cache: Cache, key: String): Boolean {
            val current = originalSpans(cache, key)
            return current.size == spans.size && current.indices.all { current[it] === spans[it] } && guard.matches(cache, key)
        }
    }

    companion object {
        private const val COALESCE_MS = 100L
        private val states = WeakHashMap<Cache, Integrity>()

        private fun integrity(cache: Cache): Integrity = synchronized(states) {
            states.getOrPut(cache) { Integrity() }
        }

        // LRU touches replace CacheSpan objects without changing the underlying bytes.
        fun originalSpans(cache: Cache, key: String): List<CacheSpan> = synchronized(cache) {
            val observer = integrity(cache).observer?.get()
            cache.getCachedSpans(key).map { observer?.originOf(it) ?: it }
        }

        fun requestVerification(cache: Cache, key: String) = synchronized(cache) {
            val observer = integrity(cache).observer?.get() ?: return@synchronized
            val scope = observer.cleanupScope ?: return@synchronized
            if (!observer.checking.add(key)) return@synchronized
            scope.launch {
                try {
                    observer.verificationPermit.withPermit {
                        runInterruptible {
                            probeCacheEntry(cache, key) {
                                val rendition = cache.streamingRendition(key)
                                cache.verifiedCompleteStreamingLength(key, rendition, DigestUse.Availability)
                            }
                        }
                    }
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: IOException) {
                    Timber.tag("StreamingCacheChanges").w("Verification interrupted")
                } catch (failure: IllegalStateException) {
                    Timber.tag("StreamingCacheChanges").d("Cache closed before verification")
                } finally {
                    synchronized(cache) { observer.checking.remove(key) }
                }
            }
            Unit
        }

        fun verified(cache: Cache) {
            integrity(cache).observer?.get()?.pending?.trySend(Unit)
        }

        fun reject(cache: Cache, key: String, identity: String?, spans: List<CacheSpan>): Unit = synchronized(cache) {
            val rejected = Rejection(identity, spans, SabrIntegrity.rejectionGuard(cache, key, identity))
            if (cache.streamingRendition(key)?.identity == identity && rejected.matches(cache, key)) {
                val state = integrity(cache)
                state.rejected[key] = rejected
                state.observer?.get()?.retireRejected(cache, key, rejected)
            }
        }

        fun isRejected(cache: Cache, key: String, identity: String?): Boolean {
            val rejected = synchronized(cache) {
                integrity(cache).rejected[key]?.takeIf { it.identity == identity && it.matches(cache, key) }
            } ?: return false
            val confirm = rejected.guard.confirm ?: return true
            if (Thread.holdsLock(cache)) return false
            return try {
                probeCacheEntry(cache, key) {
                    if (confirm(cache, key) && rejected.matches(cache, key)) 1L else null
                }
            } catch (_: IOException) {
                false
            }
        }
    }
}
