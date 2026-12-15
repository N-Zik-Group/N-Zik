package app.n_zik.android.download.utils

import java.util.concurrent.ConcurrentHashMap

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

import app.n_zik.android.playback.services.SabrIntegrity
import app.n_zik.android.playback.services.StreamingCacheReaders

/** Rechecks the physical attempt that failed a file or digest check. */
@UnstableApi
internal class DownloadCorruptionRecovery(
    private val helper: MyDownloadHelper,
    private val ledger: DownloadCommandLedger,
) {
    private val rechecking = ConcurrentHashMap.newKeySet<Download>()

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
                !rechecking.add(attempt)
            ) return@observeDownloadFailures
            scope.launch {
                val manager = startupManager.filterNotNull().first()
                reconcileCorruption(manager, cache, attempt, identity) {
                    isOwnerCurrent() && manager.downloadIndex.getDownload(attempt.request.id).matchesCompletedAttempt(attempt)
                }
            }.invokeOnCompletion { rechecking.remove(attempt) }
        }
        scope.coroutineContext[Job]?.invokeOnCompletion {
            registration.close()
            ledger.releaseCorruptRemovals()
        }
    }

    private suspend fun reconcileCorruption(
        manager: DownloadManager,
        cache: Cache,
        attempt: Download,
        identity: String?,
        isCurrent: () -> Boolean,
    ) {
        val id = attempt.request.id
        fun ownsAttempt() = attempt.state == Download.STATE_COMPLETED && helper.downloads.value[id] === attempt &&
            helper.boundDownloadCache() === cache && !ledger.hasActiveCommand(id) &&
            !helper.isNotificationCancellationPending(id) && helper.activeCleanup == null && isCurrent()
        val lease = StreamingCacheReaders.reserveIdleWhenAvailable(cache, attempt.request.cacheKey, ::ownsAttempt) ?: return
        var transferred = false
        try {
            if (identity != null && !DownloadValidator.confirmedCorruption(cache, attempt, identity)) return
            synchronized(helper) {
                if (!ownsAttempt()) return
                if (identity == null && !DownloadValidator.confirmedMissingOrShort(cache, attempt)) return
                if (!ownsAttempt()) return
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
        } finally {
            if (!transferred) lease.close()
        }
    }
}

@UnstableApi
internal fun Download?.matchesCompletedAttempt(expected: Download): Boolean =
    this?.state == Download.STATE_COMPLETED && !hasNotificationCancellation() &&
        request == expected.request && startTimeMs == expected.startTimeMs &&
        updateTimeMs == expected.updateTimeMs && contentLength == expected.contentLength
