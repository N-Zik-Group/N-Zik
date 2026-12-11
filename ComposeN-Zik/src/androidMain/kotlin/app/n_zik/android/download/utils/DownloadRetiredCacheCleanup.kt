package app.n_zik.android.download.utils

import java.util.concurrent.ConcurrentHashMap

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.DownloadIndex
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.playback.services.StreamingCacheReaders

@UnstableApi
internal fun recoverAbandonedDownloads(
    context: Context,
    owner: ProfileDownloadCommands,
    index: DownloadIndex,
    cache: Cache,
    scope: CoroutineScope,
    isCurrentPlaybackCacheKey: (String) -> Boolean,
) {
    for (key in cache.keys) {
        val metadata = cache.getContentMetadata(key)
        if (metadata.get(RETIRED_DOWNLOAD_KEY, 0L) == 1L ||
            metadata.get(OFFLINE_DOWNLOAD_RETIRED_KEY, 0L) == 1L ||
            metadata.get(OFFLINE_DOWNLOAD_STAGE_KEY, 0L) == 1L
        ) {
            scope.launch { removeRetiredDownloadKey(context, owner, index, cache, key, isCurrentPlaybackCacheKey) }
        }
    }
}

@UnstableApi
internal suspend fun removeRetiredDownloadKey(
    context: Context,
    owner: ProfileDownloadCommands,
    index: DownloadIndex,
    cache: Cache,
    key: String,
    isCurrentPlaybackCacheKey: (String) -> Boolean,
) {
    while (owner == ProfileDownloadCommands.capture(context)) {
        if (isCurrentPlaybackCacheKey(key)) {
            delay(1_000L)
            continue
        }
        val reservation = StreamingCacheReaders.reserveRetiredIdle(cache, key)
        if (reservation == null) {
            delay(1_000L)
            continue
        }
        reservation.use {
            cache.removeUnreferencedDownloadKey(index, key) {
                !isCurrentPlaybackCacheKey(key) && owner == ProfileDownloadCommands.capture(context)
            }
        }
        return
    }
}

@UnstableApi
internal class DownloadRetiredCacheCleanup(private val scope: CoroutineScope) {
    private val scheduledRequests = ConcurrentHashMap.newKeySet<DownloadRequest>()

    fun schedule(request: DownloadRequest, retire: suspend () -> Unit) {
        if (!scheduledRequests.add(request)) return
        scope.launch {
            try {
                retire()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("MyDownloadHelper").w(error, "Unable to clean redundant cached audio")
            } finally {
                scheduledRequests.remove(request)
            }
        }
    }
}
