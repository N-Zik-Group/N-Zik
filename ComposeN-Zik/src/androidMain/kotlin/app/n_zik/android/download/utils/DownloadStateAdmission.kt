@file:JvmName("MyDownloadHelperKt")
@file:JvmMultifileClass

package app.n_zik.android.download.utils

import java.io.IOException
import java.util.UUID

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.flow.update
import timber.log.Timber

import app.n_zik.android.playback.services.StreamingCacheReaders
import app.n_zik.android.playback.services.verifySabrDigest

// In-memory only. The index and original cache key stay intact until a manual retry.
internal const val DOWNLOAD_UNCERTAIN_LENGTH = -18093

@UnstableApi
internal fun DownloadRequest.retryUncertainDownload(
    helper: MyDownloadHelper,
    previous: Download,
    manager: DownloadManager,
    cache: Cache,
    isCurrent: () -> Boolean,
): DownloadRequest? {
    val key = previous.request.cacheKey
    val lease = StreamingCacheReaders.reserveIdle(cache, setOf(id, key)) ?: return null
    return try {
        lease.use {
            if (!isCurrent()) return null
            val indexed = manager.downloadIndex.getDownload(id) ?: return null
            if (!indexed.matchesCompletedAttempt(previous)) return null
            val expected = DownloadValidator.expectedDownloadLength(cache, indexed)
            val complete = expected != null && DownloadValidator.hasValidDownload(cache, key, expected) &&
                cache.verifySabrDigest(key)
            if (!manager.downloadIndex.getDownload(id).matchesCompletedAttempt(indexed) || !isCurrent()) return null
            if (complete) {
                helper.downloads.update { rows -> if (rows[id] === previous) rows + (id to indexed) else rows }
                return null
            }
            // Never merge uncertain spans into a new transfer or ask Media3 to remove them.
            val nextKey = downloadAttemptCacheKey(id, downloadAddToken(data) ?: UUID.randomUUID().toString())
            if (nextKey == key) return null
            val pending = ContentMetadataMutations().set(UNCERTAIN_DOWNLOAD_OWNER, id)
            cache.applyContentMetadataMutations(key, pending)
            if (!manager.downloadIndex.getDownload(id).matchesCompletedAttempt(indexed) || !isCurrent()) return null
            withCacheKey(nextKey)
        }
    } catch (_: IOException) {
        Timber.tag("DownloadRecovery").w("Retry index unavailable")
        null
    } catch (_: SecurityException) {
        Timber.tag("DownloadRecovery").w("Retry cache inaccessible")
        null
    }
}

internal fun canAutoDownloadInState(state: Int?): Boolean =
    state == null || state == Download.STATE_FAILED

@UnstableApi
internal fun canStartManualDownload(state: Int?): Boolean =
    canAutoDownloadInState(state) || state == Download.STATE_STOPPED

@UnstableApi
internal fun Map<String, Download>.unavailableBatchDownloadIds(
    recovering: Map<String, Download> = emptyMap(),
): Set<String> = values.asSequence()
    .filterNot { canStartManualDownload(it.state) || recovering[it.request.id] === it }
    .mapTo(HashSet()) { it.request.id }

@UnstableApi
internal fun Map<String, Download>.completedDownloadRequestIds(): Set<String> = values.asSequence()
    .filter { it.state == Download.STATE_COMPLETED }
    .mapTo(HashSet()) { it.request.id }
