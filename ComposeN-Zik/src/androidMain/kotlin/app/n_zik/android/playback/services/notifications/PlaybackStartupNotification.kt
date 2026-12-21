package app.n_zik.android.playback.services.notifications

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import app.n_zik.android.MainActivity
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.notifications.ensureStartupNotificationChannel
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile

@UnstableApi
internal class PlaybackStartupNotification(private val baseChannelId: String) {
    private var ownsForeground = false

    fun show(service: Service) {
        if (ownsForeground) return

        val channel = ensureStartupNotificationChannel(service, baseChannelId, getActiveProfile(service))
        val strings = appTextResources()
        val notification = NotificationCompat.Builder(service, channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(strings.getString(R.string.player_title))
            .setContentText(strings.getString(R.string.backup_startup_preparing_library))
            .setContentIntent(PendingIntent.getActivity(
                service,
                OPEN_LIBRARY_STARTUP_ACTIVITY_REQUEST_CODE,
                Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            ))
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(
            service, DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
        ownsForeground = true
    }

    fun remove(service: Service) {
        if (!ownsForeground) return
        ownsForeground = false
        ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    fun scheduleRemoval(service: Service, scope: CoroutineScope) {
        if (!ownsForeground) return
        scope.launch(NzikDispatchers.UI) {
            delay(30_000L)
            // A failed resume might never emit a Media3 notification update.
            remove(service)
        }
    }

    fun relinquish() {
        ownsForeground = false
    }

    private companion object {
        const val OPEN_LIBRARY_STARTUP_ACTIVITY_REQUEST_CODE = 502
    }
}
