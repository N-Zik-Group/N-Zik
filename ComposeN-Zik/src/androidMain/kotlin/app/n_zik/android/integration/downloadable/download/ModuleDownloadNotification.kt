package app.n_zik.android.integration.downloadable.download

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.notifications.ensureAppNotificationChannel
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.integration.downloadable.catalog.ModuleCatalog
import app.n_zik.android.integration.downloadable.catalog.ModuleDefinition
import app.n_zik.android.integration.downloadable.native.FfmpegModule

/** Synchronizes the per-module progress throttle across download callbacks. */
object AndroidModuleDownloadListener : ModuleDownloadListener {

    private const val TAG = "ModuleDownloadNotification"
    internal const val CHANNEL_ID = "module_download_channel"
    // Offset from the update notification (9999) so both can coexist
    private const val NOTIFICATION_ID_OFFSET = 10_000

    private val shownPercent = HashMap<String, Int>()
    private val isUpdate = HashMap<String, Boolean>()

    override fun onDownloadStarted(def: ModuleDefinition, isUpdate: Boolean) {
        val context = appContext()
        ensureAppNotificationChannel(context, CHANNEL_ID)
        synchronized(this) {
            shownPercent[def.id] = -1
            this.isUpdate[def.id] = isUpdate
        }
        notifyProgress(context, def, 0, isUpdate)
    }

    override fun onDownloadProgress(def: ModuleDefinition, progress: Float) {
        val percent = (progress * 100).toInt()
        var updating = false
        synchronized(this) {
            val last = shownPercent[def.id] ?: -1
            // 2%-step throttle, same as UpdateDownloadManager
            if (percent <= last || percent % 2 != 0) return
            shownPercent[def.id] = percent
            updating = isUpdate[def.id] ?: false
        }
        notifyProgress(appContext(), def, percent, updating)
    }

    override fun onDownloadCompleted(def: ModuleDefinition) {
        finishDownload(def, successful = true)
    }

    private fun clearProgress(def: ModuleDefinition) {
        synchronized(this) {
            shownPercent.remove(def.id)
            isUpdate.remove(def.id)
        }
    }

    private fun finishDownload(def: ModuleDefinition, successful: Boolean) {
        val context = appContext()
        clearProgress(def)
        val title = if (successful) R.string.modules_download_completed else R.string.modules_download_failed
        val name = ContextCompat.getString(context, def.displayNameRes)
        notifyOrWarn(
            context,
            def,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.extension)
                .setContentTitle(ContextCompat.getString(context, title))
                .setContentText(if (successful) "$name ${def.version}" else name)
                .setOngoing(false)
                .setAutoCancel(true)
                .build(),
        )
    }

    override fun onDownloadFailed(def: ModuleDefinition, cause: Throwable) {
        // ModuleManager already logs the cause.
        finishDownload(def, successful = false)
    }

    override fun onUninstalled(def: ModuleDefinition) {
        val context = appContext()
        ensureAppNotificationChannel(context, CHANNEL_ID)
        notifyOrWarn(
            context,
            def,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.extension)
                .setContentTitle(ContextCompat.getString(context, R.string.modules_uninstalled))
                .setContentText(ContextCompat.getString(context, def.displayNameRes) + " " + def.version)
                .setOngoing(false)
                .setAutoCancel(true)
                .build(),
        )
    }

    override fun onDownloadCancelled(def: ModuleDefinition) {
        val context = appContext()
        clearProgress(def)
        runCatching { NotificationManagerCompat.from(context).cancel(notificationId(def.id)) }
            .onFailure { Timber.tag(TAG).w(it, "Could not dismiss the module download notification") }
    }

    private fun notifyProgress(context: Context, def: ModuleDefinition, percent: Int, indeterminate: Boolean) {
        notifyOrWarn(
            context,
            def,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.extension)
                .setContentTitle(
                    ContextCompat.getString(context, if (indeterminate) R.string.modules_updating else R.string.modules_downloading),
                )
                .setContentText(def.version)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(100, percent, indeterminate)
                .addAction(0, ContextCompat.getString(context, R.string.common_action_cancel), cancelPendingIntent(context, def))
                .build(),
        )
    }

    internal fun cancelPendingIntent(context: Context, def: ModuleDefinition): PendingIntent {
        val intent = Intent(context, ModuleDownloadCancelReceiver::class.java).apply {
            action = ModuleDownloadCancelReceiver.CANCEL_ACTION
            data = Uri.fromParts("nzik-module", def.id, null)
            putExtra(ModuleDownloadCancelReceiver.EXTRA_MODULE_ID, def.id)
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId(def.id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notificationId(moduleId: String): Int =
        NOTIFICATION_ID_OFFSET + Math.floorMod(moduleId.hashCode(), 9_000)

    private fun notifyOrWarn(context: Context, def: ModuleDefinition, notification: Notification) {
        try {
            NotificationManagerCompat.from(context).notify(notificationId(def.id), notification)
            PermissionUsageJournal.record(context, PermissionFeature.DOWNLOADS, JournalPermission.NOTIFICATIONS, PermissionEventKind.USED)
        } catch (e: SecurityException) {
            Timber.tag(TAG).w(e, "Missing POST_NOTIFICATIONS permission")
        }
    }
}

/** Cancels only a catalog download requested by the app's notification. */
class ModuleDownloadCancelReceiver : BroadcastReceiver() {
    companion object {
        const val CANCEL_ACTION = "app.n_zik.android.modules.CANCEL_DOWNLOAD"
        const val EXTRA_MODULE_ID = "module_id"

        internal fun moduleToCancel(intent: Intent): String? {
            if (intent.action != CANCEL_ACTION) return null
            val id = intent.getStringExtra(EXTRA_MODULE_ID) ?: return null
            if (intent.data != Uri.fromParts("nzik-module", id, null)) return null
            return ModuleCatalog.all.firstOrNull { it.id == id }?.id
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val moduleId = moduleToCancel(intent) ?: return
        FfmpegModule.manager.cancelDownload(moduleId)
    }
}
