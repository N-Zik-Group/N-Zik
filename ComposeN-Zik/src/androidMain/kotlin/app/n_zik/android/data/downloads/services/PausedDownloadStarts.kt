package app.n_zik.android.data.downloads.services

import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements

import app.n_zik.android.R
import app.n_zik.android.data.profiles.legacy.LegacyMediaAccess
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.notifications.ensureStartupNotificationChannel
import app.n_zik.android.data.downloads.utils.MyDownloadHelper.DOWNLOAD_NOTIFICATION_CHANNEL_ID
import app.n_zik.android.data.profiles.preferences.getActiveProfile

@UnstableApi
internal fun MyDownloadService.showDownloadStartupNotification() {
    val channel = ensureStartupNotificationChannel(this, DOWNLOAD_NOTIFICATION_CHANNEL_ID, getActiveProfile(this))
    val strings = ContextCompat.getContextForLanguage(this).resources
    startForeground(
        FOREGROUND_NOTIFICATION_ID,
        NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(strings.getString(R.string.downloads_title))
            .setContentText(strings.getString(R.string.backup_startup_preparing_library))
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build(),
    )
}

/** Execute only validated mutations while detached. Media3's first attachment resumes all transfers. */
@UnstableApi
@Suppress("DEPRECATION")
internal fun DownloadManager.applyPausedCommand(intent: Intent?) {
    if (intent == null) return
    val id = intent.getStringExtra(DownloadService.KEY_CONTENT_ID)
    val reason = intent.getIntExtra(DownloadService.KEY_STOP_REASON, Download.STOP_REASON_NONE)
    when (intent.action) {
        DownloadService.ACTION_ADD_DOWNLOAD ->
            intent.getParcelableExtra<DownloadRequest>(DownloadService.KEY_DOWNLOAD_REQUEST)?.let { addDownload(it, reason) }
        DownloadService.ACTION_REMOVE_DOWNLOAD -> if (id != null) removeDownload(id)
        DownloadService.ACTION_SET_STOP_REASON ->
            if (intent.hasExtra(DownloadService.KEY_STOP_REASON)) setStopReason(id, reason)
        DownloadService.ACTION_SET_REQUIREMENTS ->
            intent.getParcelableExtra<Requirements>(DownloadService.KEY_REQUIREMENTS)?.let { requirements = it }
    }
}

@UnstableApi
internal fun ProfileDownloadCommands.isPlaybackToggle(intent: Intent?): Boolean =
    intent != null && (intent.action == DownloadService.ACTION_PAUSE_DOWNLOADS ||
        intent.action == DownloadService.ACTION_RESUME_DOWNLOADS) && matches(intent)

/** A newer start or service destruction invalidates the previous conditional stop. */
@UnstableApi
internal class PausedDownloadStop(private val service: MyDownloadService) : DownloadManager.Listener {
    private var manager: DownloadManager? = null
    private var startId = 0

    fun schedule(target: DownloadManager, id: Int) {
        cancel()
        manager = target
        startId = id
        if (target.isIdle) onIdle(target) else target.addListener(this)
    }

    override fun onIdle(downloadManager: DownloadManager) {
        if (manager !== downloadManager || !downloadManager.isIdle) return
        cancel()
        service.stopSelfResult(startId)
    }

    fun cancel() {
        manager?.removeListener(this)
        manager = null
    }
}

@UnstableApi
internal fun MyDownloadService.recordPendingPause(intent: Intent): ProfileDownloadCommands? {
    val owner = ProfileDownloadCommands.capture(this) ?: return null
    if (!owner.matches(intent) || !MyDownloadHelper.isBoundDownloadOwner(owner) ||
        LegacyMediaAccess.isProtected(this, getActiveProfile(this), ProfileDataItem.DOWNLOADS)
    ) return null
    MyDownloadHelper.pauseDownloadCommands(this, owner)
    MyDownloadHelper.getDownloadManager(this).pauseDownloads()
    return owner
}
