package app.n_zik.android.feature.rewind.screen

import androidx.work.ListenableWorker
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import timber.log.Timber

import app.n_zik.android.MainActivity
import app.n_zik.android.R
import app.n_zik.android.core.notifications.channelId
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.data.backup.startup.awaitLibraryReadyForWork
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.feature.rewind.data.RewindReminderSchedule

internal class RewindReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    internal var rescheduleHook: ((Context) -> Unit)? = null

    companion object {
        private const val TAG = "RewindReminder"
        internal const val CHANNEL_ID = "rewind"
        private const val NOTIFICATION_ID = 0x72657769 // 'rewi', stable across runs (autoCancel)

        private const val PENDING_REQUEST_CODE = 1

        internal const val EXTRA_DECK_YEAR = "rewind_deck_year"
        internal const val EXTRA_DECK_MONTH = "rewind_deck_month"
    }

    override suspend fun doWork(): Result = withRewindOwner { owner ->
        try {
            val finished = LocalDate.now().minusMonths(1)
            if (!RewindReminderSchedule.isMonthlyReminderEnabled(applicationContext)) {
                Timber.tag(TAG).i("Rewind disabled in settings: skipping the %s reminder",
                    finished.month.getDisplayName(TextStyle.FULL, Locale.getDefault()))
                Result.success()
            } else if (
                Build.VERSION.SDK_INT >= 33 &&
                applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                Timber.tag(TAG).i("POST_NOTIFICATIONS denied: skipping the %s rewind reminder",
                    finished.month.getDisplayName(TextStyle.FULL, Locale.getDefault()))
                Result.success()
            } else {
                if (ProfileWorkOwner.isBound(applicationContext, owner)) postRewindReminder(finished)
                Result.success()
            }
        } finally {
            if (ProfileWorkOwner.isBound(applicationContext, owner)) {
                rescheduleHook?.invoke(applicationContext) ?: RewindReminderSchedule.schedule(applicationContext, owner)
            }
        }
    }

    private fun postRewindReminder(finishedMonth: LocalDate) {
        val manager = NotificationManagerCompat.from(applicationContext)
        val resources = ContextCompat.getContextForLanguage(applicationContext).resources
        val monthName = finishedMonth.month.getDisplayName(TextStyle.FULL, resources.configuration.locales[0])

        val intent = Intent(applicationContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_DECK_YEAR, finishedMonth.year)
            .putExtra(EXTRA_DECK_MONTH, finishedMonth.monthValue)
        val pending = PendingIntent.getActivity(
            applicationContext,
            PENDING_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(applicationContext, channelId(CHANNEL_ID, getActiveProfile(applicationContext)))
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(resources.getString(R.string.rewind_notification_title, monthName))
                .setContentText(resources.getString(R.string.rewind_monthly_notification_description))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()
        )
        PermissionUsageJournal.record(applicationContext, PermissionFeature.REWIND, JournalPermission.NOTIFICATIONS, PermissionEventKind.USED)
        Timber.tag(TAG).i("Posted the %s rewind reminder", monthName)
    }
}

internal suspend fun CoroutineWorker.withRewindOwner(
    work: (ProfileStorageIdentity) -> ListenableWorker.Result,
): ListenableWorker.Result {
    val owner = ProfileWorkOwner.read(inputData) ?: return ListenableWorker.Result.success()
    if (!applicationContext.awaitLibraryReadyForWork()) return ListenableWorker.Result.retry()
    if (!ProfileWorkOwner.exists(applicationContext, owner)) return ListenableWorker.Result.success()
    if (!ProfileWorkOwner.isBound(applicationContext, owner)) return ListenableWorker.Result.retry()
    return work(owner)
}
