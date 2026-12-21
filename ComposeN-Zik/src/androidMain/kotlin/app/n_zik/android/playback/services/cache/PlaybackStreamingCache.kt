package app.n_zik.android.playback.services.cache

import androidx.media3.datasource.cache.Cache
import kotlinx.coroutines.launch
import app.n_zik.android.core.coroutines.NzikDispatchers
import java.io.File
import kotlin.io.path.createTempDirectory

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache

import app.n_zik.android.data.profiles.storage.cacheDatabaseProvider
import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.data.settings.exoPlayerCustomCacheKey
import app.n_zik.android.data.settings.preferences

internal fun playbackCaptureLimitBytes(context: Context, cacheSize: ExoPlayerDiskCacheMaxSize): Long =
    if (cacheSize == ExoPlayerDiskCacheMaxSize.Disabled) 0L
    else cacheSize.configuredMaxBytes(context.preferences.getInt(exoPlayerCustomCacheKey, 32)) ?: Long.MAX_VALUE

@UnstableApi
internal fun streamingCacheEvictor(context: Context, cacheSize: ExoPlayerDiskCacheMaxSize): CacheEvictor =
    when (cacheSize) {
        ExoPlayerDiskCacheMaxSize.Unlimited -> NoOpCacheEvictor()
        ExoPlayerDiskCacheMaxSize.Custom -> {
            val customCacheSize = context.preferences.getInt(exoPlayerCustomCacheKey, 32) * 1_000_000L
            LeastRecentlyUsedCacheEvictor(customCacheSize)
        }
        else -> LeastRecentlyUsedCacheEvictor(cacheSize.bytes)
    }

@UnstableApi
internal fun openPlaybackStreamingCache(
    context: Context,
    location: MediaCacheLocation,
    cacheEvictor: CacheEvictor,
    cacheChanges: StreamingCacheChanges,
    onCreated: (SimpleCache, File) -> Unit,
): SimpleCache {
    val cacheDir = location.dir ?: createTempDirectory(location.tempDirName).toFile()
    cacheDir.mkdirs()
    val privateRoot = location.dir?.let(ActiveStreamingCleanup::cacheRoot)
    return SimpleCache(
        cacheDir, cacheChanges.evictor(cacheEvictor),
        cacheDatabaseProvider(context.applicationContext, location.indexDbName),
    ).also { cache ->
        if (privateRoot != null) onCreated(cache, privateRoot)
    }
}

@UnstableApi
internal fun shutdownPlaybackStreamingCache(
    bound: ActiveStreamingCleanup.BoundCache?,
    cleanup: ((ActiveStreamingCleanup.BoundCache?) -> Unit)?,
    cache: () -> Cache?,
    changes: StreamingCacheChanges,
    onReleased: () -> Unit,
) {
    fun release() {
        try {
            cache()?.let { currentCache ->
                synchronized(currentCache) {
                    changes.close()
                    currentCache.release()
                }
            }
        } finally {
            onReleased()
        }
    }

    if (cleanup == null) {
        release()
    } else {
        // The players have closed their data sources. Keep Media3's live index until cleanup ends.
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            try {
                cleanup(bound)
            } finally {
                release()
            }
        }
    }
}
