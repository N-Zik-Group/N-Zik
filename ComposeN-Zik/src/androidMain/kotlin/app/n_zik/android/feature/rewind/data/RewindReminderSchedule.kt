package app.n_zik.android.feature.rewind.data

import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import timber.log.Timber

import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.feature.rewind.screen.RewindReminderWorker

internal object RewindReminderSchedule {
    private const val TAG = "RewindReminder"
    private const val WORK_NAME = "RewindReminderWorker"
    private const val JITTER_MS = 10L * 60 * 1000

    internal fun isMonthlyReminderEnabled(context: Context): Boolean =
        DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true) &&
        DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, true) &&
        DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_NOTIF_ENABLED, true)

    fun schedule(context: Context) {
        val owner = ProfileWorkOwner.capture(context) ?: return
        schedule(context, owner)
    }

    internal fun schedule(context: Context, owner: ProfileStorageIdentity) {
        if (!ProfileWorkOwner.isBound(context, owner)) return
        val work = WorkManager.getInstance(context)
        val workName = ProfileWorkOwner.name(WORK_NAME, owner)
        work.cancelUniqueWork(WORK_NAME)
        if (!isMonthlyReminderEnabled(context)) {
            work.cancelUniqueWork(workName)
            Timber.tag(TAG).i("Rewind monthly reminder disabled in settings: canceling pending work")
            return
        }
        val request = OneTimeWorkRequestBuilder<RewindReminderWorker>()
            .setInputData(ProfileWorkOwner.input(owner))
            .setInitialDelay(
                applyJitter(msUntilNextMonthStart(), (0L..JITTER_MS).random()),
                TimeUnit.MILLISECONDS
            )
            .build()
        work.enqueueUniqueWork(
            workName,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    internal fun msUntilNextMonthStart(now: ZonedDateTime = ZonedDateTime.now()): Long {
        val next = now.toLocalDate().plusMonths(1).withDayOfMonth(1).atStartOfDay(now.zone)
        return Duration.between(now, next).toMillis()
    }

    internal fun applyJitter(delayMs: Long, deltaMs: Long): Long =
        (delayMs + deltaMs).coerceAtLeast(0)
}
