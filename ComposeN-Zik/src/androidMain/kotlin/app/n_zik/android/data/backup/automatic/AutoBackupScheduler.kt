package app.n_zik.android.data.backup.automatic

import java.time.LocalDateTime
import java.time.Year
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import timber.log.Timber
import app.n_zik.android.data.backup.AutoBackupWorker
import app.n_zik.android.data.backup.BackupManager.INTERVAL_CUSTOM
import app.n_zik.android.data.backup.BackupManager.INTERVAL_DAILY
import app.n_zik.android.data.backup.BackupManager.INTERVAL_HOURLY
import app.n_zik.android.data.backup.BackupManager.INTERVAL_MONTHLY
import app.n_zik.android.data.backup.BackupManager.INTERVAL_NONE
import app.n_zik.android.data.backup.BackupManager.INTERVAL_WEEKLY
import app.n_zik.android.data.backup.BackupManager.PREF_CUSTOM_INTERVAL_UNIT
import app.n_zik.android.data.backup.BackupManager.PREF_CUSTOM_INTERVAL_VALUE
import app.n_zik.android.data.backup.BackupManager.PREF_DB_CHANGE
import app.n_zik.android.data.backup.BackupManager.PREF_INTERVAL
import app.n_zik.android.data.backup.BackupManager.PREF_SCHEDULE_DAY_OF_MONTH
import app.n_zik.android.data.backup.BackupManager.PREF_SCHEDULE_DAY_OF_WEEK
import app.n_zik.android.data.backup.BackupManager.PREF_SCHEDULE_HOUR
import app.n_zik.android.data.backup.BackupManager.PREF_URI
import app.n_zik.android.data.backup.BackupManager.UNIT_DAYS
import app.n_zik.android.data.backup.BackupManager.UNIT_HOURS
import app.n_zik.android.data.backup.BackupManager.UNIT_MINUTES
import app.n_zik.android.data.backup.BackupManager.UNIT_MONTHS
import app.n_zik.android.data.backup.BackupManager.UNIT_WEEKS
import app.n_zik.android.data.backup.BackupManager.calendarPreferenceRange
import app.n_zik.android.data.backup.BackupManager.isEnabled
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.profileDataPrefs

internal object AutoBackupScheduler {
    private const val WORK_NAME = "AutoBackupWorker"
    private const val CHANGE_WORK_NAME = "AutoBackupOnDatabaseChange"
    private const val DATABASE_CHANGE = "backup_database_change"

    internal fun isDatabaseChangeBackup(input: Data): Boolean = input.getBoolean(DATABASE_CHANGE, false)

    private fun cancelDatabaseChangeBackup(workManager: WorkManager, owner: ProfileStorageIdentity) {
        workManager.cancelUniqueWork(ProfileWorkOwner.name(CHANGE_WORK_NAME, owner))
    }

    internal fun scheduleBackup(context: Context, interval: Int, owner: ProfileStorageIdentity) {
        if (!ProfileWorkOwner.exists(context, owner)) return
        Timber.tag("AutoBackup").d("scheduleBackup called with interval: $interval")
        val workManager = WorkManager.getInstance(context)
        val workName = ProfileWorkOwner.name(WORK_NAME, owner)
        workManager.cancelUniqueWork(WORK_NAME)
        val prefs = profileDataPrefs(context, owner.id)
        if (interval == INTERVAL_NONE || !isEnabled(prefs) || prefs.getString(PREF_URI, "").isNullOrBlank()) {
            workManager.cancelUniqueWork(workName)
            cancelDatabaseChangeBackup(workManager, owner)
            return
        }

        val now = LocalDateTime.now()
        var targetTime = now
        val settings = prefs.all
        fun calendarPreference(key: String, defaultValue: Int): Int =
            (settings[key] as? Int)?.takeIf { it in checkNotNull(calendarPreferenceRange(key)) } ?: defaultValue

        when (interval) {
            INTERVAL_HOURLY -> {
                targetTime = now.plusHours(1)
            }
            INTERVAL_CUSTOM -> {
                val value = prefs.getInt(PREF_CUSTOM_INTERVAL_VALUE, 12).toLong()
                val unit = prefs.getInt(PREF_CUSTOM_INTERVAL_UNIT, UNIT_HOURS)
                targetTime = when (unit) {
                    UNIT_MINUTES -> now.plusMinutes(value)
                    UNIT_HOURS -> now.plusHours(value)
                    UNIT_DAYS -> now.plusDays(value)
                    UNIT_WEEKS -> now.plusWeeks(value)
                    UNIT_MONTHS -> now.plusMonths(value)
                    else -> now.plusHours(value)
                }
            }
            INTERVAL_DAILY -> {
                val hour = calendarPreference(PREF_SCHEDULE_HOUR, 2)
                targetTime = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
                if (!targetTime.isAfter(now)) {
                    targetTime = targetTime.plusDays(1)
                }
            }
            INTERVAL_WEEKLY -> {
                val hour = calendarPreference(PREF_SCHEDULE_HOUR, 2)
                val dayOfWeek = calendarPreference(PREF_SCHEDULE_DAY_OF_WEEK, 1)
                targetTime = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
                val daysUntilTarget = (dayOfWeek - targetTime.dayOfWeek.value + 7) % 7
                targetTime = targetTime.plusDays(daysUntilTarget.toLong())
                if (!targetTime.isAfter(now)) targetTime = targetTime.plusWeeks(1)
            }
            INTERVAL_MONTHLY -> {
                val hour = calendarPreference(PREF_SCHEDULE_HOUR, 2)
                val dayOfMonth = calendarPreference(PREF_SCHEDULE_DAY_OF_MONTH, 1)
                targetTime = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)

                val maxDays = targetTime.month.length(Year.isLeap(targetTime.year.toLong()))
                targetTime = targetTime.withDayOfMonth(minOf(dayOfMonth, maxDays))

                if (!targetTime.isAfter(now)) {
                    targetTime = targetTime.plusMonths(1)
                    val nextMaxDays = targetTime.month.length(Year.isLeap(targetTime.year.toLong()))
                    targetTime = targetTime.withDayOfMonth(minOf(dayOfMonth, nextMaxDays))
                }
            }
        }

        val initialDelay = ChronoUnit.MILLIS.between(now, targetTime)
        Timber.tag("AutoBackup").d("scheduleBackup: Enqueuing work with delay $initialDelay ms (Target time: $targetTime)")

        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInputData(ProfileWorkOwner.input(owner))
            .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
            .build()

        workManager.enqueueUniqueWork(
            workName,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun triggerOnChangeBackup(context: Context) {
        val owner = ProfileWorkOwner.capture(context) ?: return
        if (!ProfileWorkOwner.isBound(context, owner)) return
        val prefs = profileDataPrefs(context, owner.id)
        val interval = prefs.getInt(PREF_INTERVAL, INTERVAL_NONE)
        if (interval == INTERVAL_NONE) return

        if (!isEnabled(prefs) || !prefs.getBoolean(PREF_DB_CHANGE, false) ||
            prefs.getString(PREF_URI, "").isNullOrBlank()
        ) return

        val input = Data.Builder().putAll(ProfileWorkOwner.input(owner)).putBoolean(DATABASE_CHANGE, true).build()
        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInputData(input)
            .setInitialDelay(1, TimeUnit.MINUTES)
            .build()

        // Coalesce bursts without pushing the deadline back or replacing a running backup.
        WorkManager.getInstance(context).enqueueUniqueWork(
            ProfileWorkOwner.name(CHANGE_WORK_NAME, owner),
            ExistingWorkPolicy.KEEP,
            request
        )
    }
    fun cancel(context: Context, owner: ProfileStorageIdentity) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(ProfileWorkOwner.name(WORK_NAME, owner))
        cancelDatabaseChangeBackup(workManager, owner)
    }
}
