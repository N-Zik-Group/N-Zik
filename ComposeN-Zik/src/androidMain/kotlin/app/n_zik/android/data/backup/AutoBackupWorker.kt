package app.n_zik.android.data.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import timber.log.Timber

import app.n_zik.android.data.backup.startup.awaitLibraryReadyForWork

class AutoBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val owner = ProfileWorkOwner.read(inputData) ?: return Result.success()
        if (!applicationContext.awaitLibraryReadyForWork()) return Result.retry()
        if (!ProfileWorkOwner.exists(applicationContext, owner)) return Result.success()
        val preferences = profileDataPrefs(applicationContext, owner.id)
        if (!BackupManager.isEnabled(preferences)) return Result.success()
        val databaseChange = BackupManager.isDatabaseChangeBackup(inputData)
        if (preferences.getInt(BackupManager.PREF_INTERVAL, BackupManager.INTERVAL_NONE) == BackupManager.INTERVAL_NONE ||
            (databaseChange && !preferences.getBoolean(BackupManager.PREF_DB_CHANGE, false))
        ) return Result.success()
        Timber.tag("AutoBackup").d("AutoBackupWorker started")
        val uriString = preferences.getString(BackupManager.PREF_URI, "") ?: ""
            
        if (uriString.isEmpty()) {
            Timber.tag("AutoBackup").d("No backup location set for profile %s", owner.id)
            return Result.success()
        }

        val success = BackupManager.executeBackup(applicationContext, uriString, owner)
        
        // Reschedule the next exact occurrence
        val interval = preferences.getInt(BackupManager.PREF_INTERVAL, BackupManager.INTERVAL_NONE)
        Timber.tag("AutoBackup").d("AutoBackupWorker interval after backup: $interval")
        
        if (!databaseChange && interval != BackupManager.INTERVAL_NONE) {
            BackupManager.scheduleBackup(applicationContext, interval, owner)
        }
        
        Timber.tag("AutoBackup").i("AutoBackupWorker finished with success: $success")
        return if (success) Result.success() else Result.failure()
    }
}
