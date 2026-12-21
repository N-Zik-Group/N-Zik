@file:JvmName("MyDownloadHelperKt")
@file:JvmMultifileClass

package app.n_zik.android.data.downloads.utils.submission

import java.io.IOException
import java.util.UUID
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.data.downloads.utils.validation.DownloadValidator
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.metadata.downloadAddToken
import app.n_zik.android.data.downloads.utils.validation.matchesCompletedAttempt
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.sabr.verifySabrDigest
import app.n_zik.android.core.coroutines.NzikDispatchers

// In-memory only. The index and original cache key stay intact until a manual retry.
internal const val DOWNLOAD_UNCERTAIN_LENGTH = -18093

@UnstableApi
internal suspend fun DownloadRequest.retryUncertainDownload(
    helper: MyDownloadHelper,
    previous: Download,
    manager: DownloadManager,
    cache: Cache,
    ownsStorage: () -> Boolean = { true },
    onAccepted: () -> Unit = {},
    isCurrent: () -> Boolean,
): DownloadRequest? {
    val key = previous.request.cacheKey
    val index = manager.downloadIndex
    val lease = StreamingCacheReaders.reserveIdle(cache, setOf(id, key)) ?: return null
    return try {
        lease.use {
            if (!synchronized(helper) { isCurrent() }) return null
            val (indexed, next) = withContext(NzikDispatchers.DATA) {
                val indexed = index.getDownload(id) ?: return@withContext null
                if (!indexed.matchesCompletedAttempt(previous)) return@withContext null
                val expected = DownloadValidator.expectedDownloadLength(cache, indexed)
                val complete = expected != null && DownloadValidator.hasValidDownload(cache, key, expected) &&
                    cache.verifySabrDigest(key)
                ensureActive()
                if (!index.getDownload(id).matchesCompletedAttempt(indexed) || !ownsStorage()) return@withContext null
                if (complete) return@withContext indexed to null
                // Never merge uncertain spans into a new transfer or ask Media3 to remove them.
                val nextKey = downloadAttemptCacheKey(id, downloadAddToken(data) ?: UUID.randomUUID().toString())
                if (nextKey == key) return@withContext null
                indexed to withCacheKey(nextKey)
            } ?: return null
            if (next != null) {
                if (!synchronized(helper) { isCurrent() }) return null
                val marked = withContext(NzikDispatchers.DATA) {
                    if (!index.getDownload(id).matchesCompletedAttempt(indexed)) return@withContext false
                    ensureActive()
                    cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(UNCERTAIN_DOWNLOAD_OWNER, id))
                    index.getDownload(id).matchesCompletedAttempt(indexed) && ownsStorage()
                }
                if (!marked) return null
            }
            synchronized(helper) {
                if (!isCurrent()) return null
                if (next == null) {
                    helper.downloads.update { rows -> if (rows[id] === previous) rows + (id to indexed) else rows }
                } else onAccepted()
                next
            }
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
