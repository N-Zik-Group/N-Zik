package app.n_zik.android.download.utils

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadProgress
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import java.util.UUID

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
