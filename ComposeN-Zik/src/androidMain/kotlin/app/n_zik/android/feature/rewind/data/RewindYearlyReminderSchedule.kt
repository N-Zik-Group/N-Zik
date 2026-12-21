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
import app.n_zik.android.feature.rewind.screen.RewindYearlyReminderWorker

internal object RewindYearlyReminderSchedule {
    private const val TAG = "RewindYearlyReminder"
    private const val WORK_NAME = "RewindYearlyReminderWorker"
    private const val JITTER_MS = 10L * 60 * 1000

    internal fun isYearlyReminderEnabled(context: Context): Boolean =
        DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true) &&
        DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, true) &&
        DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_NOTIF_ENABLED, true)

    fun schedule(context: Context) {
        val owner = ProfileWorkOwner.capture(context) ?: return
        schedule(context, owner)
    }

    internal fun schedule(context: Context, owner: ProfileStorageIdentity) {
        if (!ProfileWorkOwner.isBound(context, owner)) return
        val work = WorkManager.getInstance(context)
        val workName = ProfileWorkOwner.name(WORK_NAME, owner)
        work.cancelUniqueWork(WORK_NAME)
        if (!isYearlyReminderEnabled(context)) {
            work.cancelUniqueWork(workName)
            Timber.tag(TAG).i("Rewind yearly reminder disabled in settings: canceling pending work")
            return
        }
        val request = OneTimeWorkRequestBuilder<RewindYearlyReminderWorker>()
            .setInputData(ProfileWorkOwner.input(owner))
            .setInitialDelay(
                applyJitter(msUntilNextYearStart(), (0L..JITTER_MS).random()),
                TimeUnit.MILLISECONDS
            )
            .build()
        work.enqueueUniqueWork(
            workName,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    internal fun msUntilNextYearStart(now: ZonedDateTime = ZonedDateTime.now()): Long {
        val next = now.toLocalDate().plusYears(1).withMonth(1).withDayOfMonth(1).atStartOfDay(now.zone)
        return Duration.between(now, next).toMillis()
    }

    internal fun applyJitter(delayMs: Long, deltaMs: Long): Long =
        (delayMs + deltaMs).coerceAtLeast(0)
}
