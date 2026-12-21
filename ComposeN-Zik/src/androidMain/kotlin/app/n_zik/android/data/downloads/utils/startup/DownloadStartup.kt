package app.n_zik.android.data.downloads.utils.startup

import java.util.UUID
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadProgress
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import timber.log.Timber
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.legacy.LegacyMediaAccess
import app.n_zik.android.data.downloads.services.DownloadProgressNotification
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.submission.downloadAttemptCacheKey

internal const val DOWNLOAD_STARTUP_HOLD = -18091

@UnstableApi
internal fun DownloadRequest.hasOwnedAttemptKey(): Boolean {
    val token = cacheKey.removePrefix("nzik-download:").removeSuffix(":$id")
    return cacheKey == downloadAttemptCacheKey(id, token) &&
        runCatching { UUID.fromString(token).toString() == token }.getOrDefault(false)
}

@UnstableApi
internal fun Download.isPendingStartupTransfer(): Boolean =
    state == Download.STATE_STOPPED && stopReason == DOWNLOAD_STARTUP_HOLD

@UnstableApi
internal fun Download.forDownloadQueue(): Download =
    if (isPendingStartupTransfer()) withStartupState(Download.STATE_QUEUED, Download.STOP_REASON_NONE) else this

@UnstableApi
internal fun Download.withStartupState(state: Int, stopReason: Int): Download =
    Download(
        request, state, startTimeMs, updateTimeMs, contentLength, stopReason, Download.FAILURE_REASON_NONE,
        DownloadProgress().also {
            it.bytesDownloaded = bytesDownloaded
            it.percentDownloaded = percentDownloaded
        },
    )

@UnstableApi
internal fun DownloadManager.whenInitialized(action: () -> Unit) {
    if (isInitialized) {
        action()
        return
    }
    addListener(object : DownloadManager.Listener {
        override fun onInitialized(downloadManager: DownloadManager) {
            downloadManager.removeListener(this)
            action()
        }
    })
}

@UnstableApi
internal suspend fun MyDownloadHelper.restoreDownloadsOnForeground(
    context: Context,
    startupManager: StateFlow<DownloadManager?>,
) {
    val manager = startupManager.first { it != null } ?: return
    val owner = ProfileDownloadCommands.capture(context)
    val protected = LegacyMediaAccess.isProtected(context, getActiveProfile(context), ProfileDataItem.DOWNLOADS)
    val paused = owner?.isPaused(context) == true
    val queue = if (protected || owner == null || !isBoundDownloadOwner(owner)) {
        emptyList()
    } else {
        manager.currentDownloads
    }
    DownloadProgressNotification(context).reconcilePaused(queue, paused, batchTotal, batchCompleted)
    if (!paused && owner != null && queue.any(Download::isPendingStartupTransfer)) {
        startRestoredDownloads(context, owner, manager)
    }
}

@UnstableApi
internal suspend fun MyDownloadHelper.startPendingStartupTransfers(
    context: Context,
    owner: ProfileDownloadCommands,
    manager: DownloadManager,
) {
    repeat(3) { attempt ->
        if (!isBoundDownloadOwner(owner) || owner != ProfileDownloadCommands.capture(context) ||
            owner.isPaused(context) || manager.currentDownloads.none(Download::isPendingStartupTransfer)
        ) return
        val error = owner.sendRestore(context).exceptionOrNull() ?: return
        if (error !is IllegalStateException || attempt == 2) {
            Timber.tag("MyDownloadHelper").w(error, "The pending download queue could not be started")
            return
        }
        delay(1_000L)
    }
}
