package app.n_zik.android.data.downloads.utils.validation

import app.n_zik.android.data.downloads.utils.startup.withStartupState
import app.n_zik.android.data.downloads.utils.submission.DOWNLOAD_UNCERTAIN_LENGTH
import app.n_zik.android.data.downloads.utils.submission.DownloadCommandLedger
import app.n_zik.android.data.downloads.utils.submission.cacheKey

import java.io.IOException

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.playback.services.sabr.SabrIntegrity
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.manager.removeDownload
import app.n_zik.android.data.downloads.utils.notifications.hasNotificationCancellation

/** Rechecks the physical attempt that failed a file or digest check. */
@UnstableApi
internal class DownloadCorruptionRecovery(
    private val helper: MyDownloadHelper,
    private val ledger: DownloadCommandLedger,
) {
    fun observe(
        cache: Cache,
        scope: CoroutineScope,
        startupManager: StateFlow<DownloadManager?>,
        isOwnerCurrent: () -> Boolean,
    ) {
        val registration = SabrIntegrity.observeDownloadFailures(cache) { key, identity ->
            val rows = helper.downloads.value
            val attempt = rows[key] ?: rows[key.substringAfterLast(':')]
            if (attempt?.state != Download.STATE_COMPLETED || attempt.request.cacheKey != key ||
                !ledger.beginCheck(attempt)
            ) return@observeDownloadFailures
            var retired = false
            scope.launch {
                val manager = startupManager.filterNotNull().first()
                retired = reconcileCorruption(manager, cache, attempt, identity, isOwnerCurrent)
            }.invokeOnCompletion { ledger.finishCheck(attempt, retired) }
        }
        scope.coroutineContext[Job]?.invokeOnCompletion {
            registration.close()
            ledger.releaseCorruptRemovals()
        }
    }

    suspend fun retireAtStartup(
        manager: DownloadManager,
        cache: Cache,
        attempt: Download,
        identity: String?,
        isCurrent: () -> Boolean,
    ): Boolean {
        ledger.startOrJoinCheck(attempt)?.let { return it.await() }
        var retired = false
        try {
            retired = reconcileCorruption(manager, cache, attempt, identity, isCurrent)
            return retired
        } finally {
            ledger.finishCheck(attempt, retired)
        }
    }

    private fun ownsCompletedAttempt(
        manager: DownloadManager,
        cache: Cache,
        attempt: Download,
        isCurrent: () -> Boolean,
    ): Boolean {
        val id = attempt.request.id
        return attempt.state == Download.STATE_COMPLETED && helper.downloads.value[id] === attempt &&
            helper.boundDownloadCache() === cache && !ledger.hasActiveCommand(id) &&
            !helper.isNotificationCancellationPending(id) && helper.activeCleanup == null && isCurrent() &&
            manager.downloadIndex.getDownload(id).matchesCompletedAttempt(attempt)
    }

    suspend fun offerManualRetry(
        manager: DownloadManager,
        cache: Cache,
        attempt: Download,
        isCurrent: () -> Boolean,
    ) {
        fun ownsAttempt() = ownsCompletedAttempt(manager, cache, attempt, isCurrent)
        try {
            StreamingCacheReaders.reserveIdleWhenAvailable(cache, attempt.request.cacheKey, ::ownsAttempt)?.use {
                synchronized(helper) {
                    if (!ownsAttempt() || !DownloadValidator.needsManualRetry(cache, attempt)) return
                    exposeRetry(attempt)
                }
            }
        } catch (_: IOException) {
            Timber.tag("DownloadRecovery").w("Download index unavailable for retry")
        } catch (_: SecurityException) {
            Timber.tag("DownloadRecovery").w("Download inaccessible for retry")
        }
    }

    private fun exposeRetry(attempt: Download) {
        val id = attempt.request.id
        val retry = attempt.withStartupState(Download.STATE_STOPPED, DOWNLOAD_UNCERTAIN_LENGTH)
        helper.downloads.update { rows -> if (rows[id] === attempt) rows + (id to retry) else rows }
    }

    private suspend fun reconcileCorruption(
        manager: DownloadManager,
        cache: Cache,
        attempt: Download,
        identity: String?,
        isCurrent: () -> Boolean,
    ): Boolean {
        val id = attempt.request.id
        fun ownsAttempt() = ownsCompletedAttempt(manager, cache, attempt, isCurrent)
        val lease = try {
            StreamingCacheReaders.reserveIdleWhenAvailable(cache, attempt.request.cacheKey, ::ownsAttempt)
        } catch (_: IOException) {
            Timber.tag("DownloadRecovery").w("Download index unavailable")
            null
        } ?: return false
        var transferred = false
        try {
            if (identity == null && DownloadValidator.expectedDownloadLength(cache, attempt) != null &&
                DownloadValidator.needsManualRetry(cache, attempt)
            ) {
                synchronized(helper) {
                    if (!ownsAttempt()) return false
                    exposeRetry(attempt)
                }
                return false
            }
            val damaged = if (identity == null) DownloadValidator.confirmedMissingOrShort(cache, attempt)
                else DownloadValidator.confirmedCorruption(cache, attempt, identity)
            if (!damaged) return false
            synchronized(helper) {
                if (!ownsAttempt()) return false
                ledger.holdCorruptRemoval(attempt, lease)
                transferred = true
                try {
                    manager.removeDownload(id)
                } catch (error: RuntimeException) {
                    ledger.releaseRestartReservation(attempt, removed = true)
                    throw error
                }
                helper.downloads.update { rows -> if (rows[id] === attempt) rows - id else rows }
            }
            return true
        } catch (_: IOException) {
            Timber.tag("DownloadRecovery").w("Download index unavailable")
            return false
        } catch (_: SecurityException) {
            Timber.tag("DownloadRecovery").w("Download inaccessible")
            return false
        } finally {
            if (!transferred) lease.close()
        }
    }
}

@UnstableApi
internal fun Download?.matchesCompletedAttempt(expected: Download): Boolean =
    this?.state == Download.STATE_COMPLETED && !hasNotificationCancellation() &&
        request == expected.request && startTimeMs == expected.startTimeMs &&
        updateTimeMs == expected.updateTimeMs && contentLength == expected.contentLength &&
        (contentLength > 0L || request.cacheKey != request.id || bytesDownloaded == expected.bytesDownloaded)
