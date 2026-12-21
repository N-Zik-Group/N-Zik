package app.n_zik.android.playback.services.transport

import kotlin.system.exitProcess

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.R
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.notifications.channelId
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern.Companion.SleepTimerNotificationChannelId
import app.n_zik.android.playback.services.PlayerServiceModern.Companion.SleepTimerNotificationId
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.data.profiles.preferences.getActiveProfile

@UnstableApi
internal class PlaybackSleepTimerControls(
    private val context: Context,
    private val timer: PlaybackSleepTimer,
    private val currentPlayer: () -> Player,
    private val currentNotificationManager: () -> NotificationManager?,
    private val cancelBoundaryPause: () -> Unit,
    private val refreshBoundary: () -> Unit,
    private val stopPlaybackService: () -> Unit,
) {
    val millisLeft get() = timer.millisLeft

    fun start(delayMillis: Long) {
        val replacingTrackEnd = timer.isArmedForTrackEnd
        timer.start(delayMillis, ::notifyExpired, ::shutDown)
        if (replacingTrackEnd) refreshBoundary()
    }

    fun startAtTrackEnd() {
        val owner = currentPlayer()
        val window = currentPlayer().currentSleepTimerWindow() ?: return
        if (!timer.startAtCurrentTrackEnd(owner, window, ::notifyExpired, ::shutDown)) return
        cancelBoundaryPause()
        refreshBoundary()
    }

    fun cancel() {
        val restoringPlayback = timer.isArmedForTrackEnd
        timer.cancel()
        if (restoringPlayback) refreshBoundary()
    }

    private fun notifyExpired() {
        val notification = NotificationCompat
            .Builder(context, channelId(SleepTimerNotificationChannelId, getActiveProfile(context)))
            .setContentTitle(appTextResources().getString(R.string.player_sleep_timer_finished_message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .build()

        currentNotificationManager()?.let { manager ->
            manager.notify(SleepTimerNotificationId, notification)
            PermissionUsageJournal.record(
                context, PermissionFeature.PLAYBACK, JournalPermission.NOTIFICATIONS, PermissionEventKind.USED,
            )
        }
    }

    private fun shutDown() {
        MyDownloadHelper.cancelOfflineDownloadsForExit()
        stopPlaybackService()
        exitProcess(0)
    }
}
