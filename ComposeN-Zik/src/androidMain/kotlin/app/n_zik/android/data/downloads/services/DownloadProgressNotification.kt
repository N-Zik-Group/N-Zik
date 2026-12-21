package app.n_zik.android.data.downloads.services

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.NotificationUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadService
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.R
import app.n_zik.android.core.notifications.channelId
import app.n_zik.android.data.downloads.utils.MyDownloadHelper.DOWNLOAD_NOTIFICATION_CHANNEL_ID
import app.n_zik.android.data.downloads.utils.metadata.downloadDisplayName
import app.n_zik.android.data.downloads.utils.notifications.hasNotificationCancellation
import app.n_zik.android.data.downloads.utils.startup.isPendingStartupTransfer
import java.text.NumberFormat

internal const val PAUSED_DOWNLOAD_NOTIFICATION_ID = FOREGROUND_NOTIFICATION_ID + 2

/** Builds both service and paused notifications without retaining a service instance. */
@UnstableApi
internal class DownloadProgressNotification(context: Context) {
    private val context = context.applicationContext
    private val commands = ProfileDownloadCommands.capture(this.context)

    fun reconcilePaused(downloads: List<Download>, isPaused: Boolean, total: Int, completed: Int) {
        val pending = downloads.filter {
            it.state == Download.STATE_QUEUED || it.state == Download.STATE_DOWNLOADING || it.isPendingStartupTransfer()
        }
        if (isPaused && pending.isNotEmpty() && commands != null) {
            NotificationUtil.setNotification(context, PAUSED_DOWNLOAD_NOTIFICATION_ID, build(pending, true, total, completed))
        } else {
            NotificationManagerCompat.from(context).cancel(PAUSED_DOWNLOAD_NOTIFICATION_ID)
        }
    }

    fun build(downloads: List<Download>, isPaused: Boolean, total: Int, completed: Int): Notification {
        val strings = ContextCompat.getContextForLanguage(context).resources

        val outstanding = downloads.filterNot { it.state == Download.STATE_REMOVING || it.hasNotificationCancellation() }
        val activeDownload = outstanding.firstOrNull { it.state == Download.STATE_DOWNLOADING } ?: outstanding.firstOrNull()
        val currentDownloadName = activeDownload?.request?.data?.let { downloadDisplayName(Util.fromUtf8Bytes(it)) }

        val downloadProgress = byteProgress(outstanding)
        val status = if (total > 0) strings.getString(R.string.downloads_progress, completed, total)
        else strings.getString(R.string.downloads_in_progress, outstanding.size)
        val message = if (downloadProgress != null) {
            val percent = NumberFormat.getPercentInstance(strings.configuration.locales[0]).format(downloadProgress / 100.0)
            "$status ($percent)"
        } else status

        if (!isPaused) {
            NotificationManagerCompat.from(context).cancel(PAUSED_DOWNLOAD_NOTIFICATION_ID)
        }

        val notification = NotificationCompat.Builder(context, channelId(DOWNLOAD_NOTIFICATION_CHANNEL_ID, getActiveProfile(context)))
        val target = commands
        if (target != null && isPaused) {
            val intent = target.intent(context, DownloadService.ACTION_RESUME_DOWNLOADS)
            val pendingIntent = PendingIntent.getService(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            notification.addAction(R.drawable.play, strings.getString(R.string.downloads_action_resume), pendingIntent)
        } else if (target != null) {
            val intent = target.intent(context, DownloadService.ACTION_PAUSE_DOWNLOADS)
            val pendingIntent = PendingIntent.getService(context, 3, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            notification.addAction(R.drawable.pause, strings.getString(R.string.player_notification_pause), pendingIntent)
        }

        if (target != null) {
            val cancel = target.intent(context, MyDownloadService.ACTION_CANCEL_ONGOING)
            val cancelIntent = PendingIntent.getService(context, 1, cancel, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            notification.addAction(R.drawable.close, strings.getString(R.string.common_action_cancel), cancelIntent)
        }

        return notification
            .setSmallIcon(R.drawable.download_progress)
            .setContentTitle(strings.getString(R.string.downloads_title))
            .setContentText(currentDownloadName ?: message)
            .setSubText(message)
            .setProgress(100, downloadProgress ?: 0, downloadProgress == null)
            .setOngoing(!isPaused)
            .setShowWhen(false)
            .build()
    }

    private fun byteProgress(downloads: List<Download>): Int? {
        var totalBytes = 0.0
        var downloadedBytes = 0.0
        for (row in downloads) {
            val length = row.contentLength
            if (length < 0L) return null
            totalBytes += length
            downloadedBytes += row.bytesDownloaded.coerceIn(0L, length)
        }
        if (totalBytes == 0.0) return null
        return (downloadedBytes / totalBytes * 100).toInt().coerceIn(0, 100)
    }
}
