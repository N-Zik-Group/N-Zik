package app.n_zik.android.playback.services

import java.util.IdentityHashMap
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import app.n_zik.android.utils.coroutines.NzikDispatchers

/** Publishes a fresh revision even when two mutations leave the same byte total. */
@UnstableApi
internal class StreamingCacheChanges {
    data class Snapshot(val bytes: Long, val revision: Long)

    private val pending = Channel<Unit>(Channel.CONFLATED)
    private val origins = IdentityHashMap<CacheSpan, CacheSpan>()
    private val snapshots = MutableStateFlow<Snapshot?>(null)
    private var observation: Job? = null
    val state = snapshots.asStateFlow()

    fun observe(cache: Cache, scope: CoroutineScope) {
        observation = scope.launch(NzikDispatchers.DATA) {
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
    }

    /** Detaches callbacks under the cache monitor before the owning player releases it. */
    fun close() {
        observation?.cancel()
        observation = null
        pending.cancel()
        origins.clear()
        snapshots.value = null
    }

    /** Returns the span's original instance while the caller holds the cache monitor. */
    fun originOf(span: CacheSpan): CacheSpan? = origins[span]

    fun evictor(delegate: CacheEvictor): CacheEvictor = object : CacheEvictor by delegate {
        override fun onSpanAdded(cache: Cache, span: CacheSpan) {
            origins[span] = span
            delegate.onSpanAdded(cache, span)
            pending.trySend(Unit)
        }

        override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
            origins.remove(span)
            delegate.onSpanRemoved(cache, span)
            pending.trySend(Unit)
        }

        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
            origins[newSpan] = origins.remove(oldSpan) ?: oldSpan
            delegate.onSpanTouched(cache, oldSpan, newSpan)
        }
    }

    private companion object {
        const val COALESCE_MS = 100L
    }
}
