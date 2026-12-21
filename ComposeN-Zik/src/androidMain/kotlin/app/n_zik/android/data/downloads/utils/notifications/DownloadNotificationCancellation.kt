package app.n_zik.android.data.downloads.utils.notifications

import app.n_zik.android.data.downloads.utils.startup.whenInitialized

import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest

import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.manager.removeDownload

internal const val DOWNLOAD_NOTIFICATION_CANCEL = -18092

@get:UnstableApi
internal val DownloadRequest.progressiveCacheKey: String
    get() = customCacheKey ?: uri.toString()

@UnstableApi
internal fun Download.hasNotificationCancellation(): Boolean =
    stopReason == DOWNLOAD_NOTIFICATION_CANCEL && !isTerminalState

/** Holds each claim on the manager's application looper until the corresponding callback. */
@UnstableApi
internal class DownloadNotificationCancellation(
    internal val isOwnerCurrent: () -> Boolean,
) : DownloadManager.Listener {
    companion object {
        internal fun forOwner(
            context: Context,
            owner: ProfileDownloadCommands?,
            protected: Boolean,
        ): DownloadNotificationCancellation = DownloadNotificationCancellation {
            !protected && owner != null && owner == ProfileDownloadCommands.capture(context)
        }
    }

    private class Claim(val attempt: Download, val lease: Closeable) {
        var removalSubmitted = false
        @Volatile var conflictingAttempt: Download? = null
    }

    private val claims = ConcurrentHashMap<String, Claim>()

    fun isPending(id: String): Boolean = claims.containsKey(id)

    fun markExplicitRemoval(id: String) {
        claims[id]?.removalSubmitted = true
    }

    /** Rejects a marker if a different attempt reached the worker ahead of this command. */
    fun mayPersist(download: Download, previous: () -> Download?): Boolean {
        val claim = claims[download.request.id] ?: return false
        if (claim.attempt.sameAttemptAs(download)) return true
        claim.conflictingAttempt = previous()?.takeIf { it.sameAttemptAs(download) }
        return false
    }

    fun cancelOngoing(manager: DownloadManager, reserve: (Download) -> Closeable?) {
        if (!isOwnerCurrent()) return
        for (download in manager.currentDownloads) {
            val id = download.request.id
            if (claims.containsKey(id) || !download.canClaimCancellation()) continue
            val lease = reserve(download) ?: continue
            claims[id] = Claim(download, lease)
            manager.setStopReason(id, DOWNLOAD_NOTIFICATION_CANCEL)
        }
    }

    override fun onDownloadChanged(manager: DownloadManager, download: Download, finalException: Exception?) {
        val id = download.request.id
        val claim = claims[id] ?: return
        when {
            !claim.attempt.sameAttemptAs(download) -> {
                if (download.state == Download.STATE_STOPPED && download.hasNotificationCancellation()) {
                    val previous = claim.conflictingAttempt?.takeIf { it.sameAttemptAs(download) }
                    if (previous != null && isOwnerCurrent() && !claim.removalSubmitted) {
                        manager.setStopReason(id, previous.stopReason)
                    }
                    release(id)
                }
            }
            download.isTerminalState -> release(id)
            download.state == Download.STATE_REMOVING -> claim.removalSubmitted = true
            download.state == Download.STATE_STOPPED && download.hasNotificationCancellation() &&
                !claim.removalSubmitted -> {
                if (isOwnerCurrent()) {
                    claim.removalSubmitted = true
                    manager.removeDownload(id)
                } else {
                    release(id)
                }
            }
        }
    }

    override fun onDownloadRemoved(manager: DownloadManager, download: Download) {
        val id = download.request.id
        if (claims[id]?.attempt?.sameAttemptAs(download) == true) release(id)
    }

    override fun onIdle(manager: DownloadManager) {
        val live = manager.currentDownloads.mapTo(mutableSetOf()) { it.request.id }
        claims.keys.filterNot(live::contains).forEach(::release)
    }

    private fun release(id: String) {
        claims.remove(id)?.lease?.close()
    }

    private fun Download.sameAttemptAs(other: Download): Boolean =
        request == other.request && startTimeMs == other.startTimeMs

    private fun Download.canClaimCancellation(): Boolean =
        state == Download.STATE_QUEUED || state == Download.STATE_DOWNLOADING ||
            state == Download.STATE_STOPPED || state == Download.STATE_RESTARTING
}

@UnstableApi
internal fun coordinateDownloadNotificationCancellation(
    isBoundOwner: () -> Boolean,
    cancelCopies: () -> Unit,
    getManager: () -> DownloadManager,
    boundCache: () -> Cache?,
    publishedDownloads: () -> Collection<Download>,
    cancellation: () -> DownloadNotificationCancellation,
    reserve: (DownloadRequest, Cache) -> Closeable?,
) {
    if (!isBoundOwner()) return
    cancelCopies()
    val manager = getManager()
    val cache = boundCache() ?: return
    manager.whenInitialized {
        val keysInUse = (manager.currentDownloads + publishedDownloads())
            .groupBy { it.request.progressiveCacheKey }
        cancellation().cancelOngoing(manager) { row ->
            val request = row.request
            val key = request.progressiveCacheKey
            if (keysInUse[key].orEmpty().any { it.request.id != request.id }) null
            else reserve(request, cache)
        }
    }
}
