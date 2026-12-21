package app.n_zik.android.data.backup

import android.app.Application
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AutoBackupSchedulingTest {
    @Test
    fun `database changes coalesce independently from the regular backup schedule`() {
        val context = RuntimeEnvironment.getApplication()
        val owner = checkNotNull(ProfileWorkOwner.capture(context))
        val regularWork = ProfileWorkOwner.name("AutoBackupWorker", owner)
        val changeWork = ProfileWorkOwner.name("AutoBackupOnDatabaseChange", owner)
        val workManager = mockk<WorkManager>(relaxed = true)
        profileDataPrefs(context, owner.id).edit()
            .putBoolean(BackupManager.PREF_ENABLED, true)
            .putBoolean(BackupManager.PREF_DB_CHANGE, true)
            .putString(BackupManager.PREF_URI, "content://backup/tree/root")
            .putInt(BackupManager.PREF_INTERVAL, BackupManager.INTERVAL_DAILY)
            .commit()

        mockkObject(WorkManager.Companion)
        try {
            every { WorkManager.getInstance(context) } returns workManager
            BackupManager.scheduleBackup(context, BackupManager.INTERVAL_DAILY, owner)
            repeat(2) { BackupManager.triggerOnChangeBackup(context) }

            verify(exactly = 1) {
                workManager.enqueueUniqueWork(regularWork, ExistingWorkPolicy.REPLACE, any<OneTimeWorkRequest>())
            }
            verify(exactly = 2) {
                workManager.enqueueUniqueWork(changeWork, ExistingWorkPolicy.KEEP, any<OneTimeWorkRequest>())
            }
            verify(exactly = 0) { workManager.cancelUniqueWork(regularWork) }

            BackupManager.scheduleBackup(context, BackupManager.INTERVAL_NONE, owner)
            verify(exactly = 1) { workManager.cancelUniqueWork(regularWork) }
            verify(exactly = 1) { workManager.cancelUniqueWork(changeWork) }
        } finally {
            unmockkObject(WorkManager.Companion)
        }
    }
}
