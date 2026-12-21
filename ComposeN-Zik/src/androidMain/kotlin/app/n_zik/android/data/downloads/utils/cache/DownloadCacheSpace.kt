package app.n_zik.android.data.downloads.utils.cache

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.playback.services.sabr.SabrIntegrity
import app.n_zik.android.core.coroutines.NzikDispatchers

@UnstableApi
internal class DownloadCacheSpace {
    private val changes = MutableStateFlow(0L)

    fun bytes(cache: Cache): Flow<Long> = changes
        .map { cache.cacheSpace }
        .distinctUntilChanged()
        .flowOn(NzikDispatchers.DATA)

    fun evictor(delegate: CacheEvictor): CacheEvictor = object : CacheEvictor by delegate {
        override fun onSpanAdded(cache: Cache, span: CacheSpan) {
            SabrIntegrity.invalidate(cache, span.key, download = true)
            delegate.onSpanAdded(cache, span)
            changes.update { it + 1 }
        }

        override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
            SabrIntegrity.invalidate(cache, span.key, download = true)
            delegate.onSpanRemoved(cache, span)
            changes.update { it + 1 }
        }
    }
}
