package app.n_zik.android.feature.maintenance.components

import android.app.Application
import app.n_zik.android.feature.rewind.screen.RewindReminderWorker
import app.n_zik.android.feature.rewind.screen.RewindYearlyReminderWorker
import app.n_zik.android.data.backup.automatic.AutoBackupScheduler
import app.n_zik.android.feature.rewind.data.RewindPlaylistSchedule
import app.n_zik.android.feature.rewind.data.RewindMonthlyPlaylistWorker
import app.n_zik.android.feature.rewind.data.RewindPostImportRegenerationWorker
import app.n_zik.android.feature.rewind.data.RewindYearlyPlaylistWorker
import app.n_zik.android.integration.musicbrainz.workers.MbBackfillWorker
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pins [MAINTENANCE_JOB_NAMES] (the sheet's scheduled-jobs row) to the scheduled
 * work name of each of the seven workers, read by reflection (precedent:
 * [app.n_zik.android.feature.rewind.data.RewindPlaylistWorkersTest]). If a worker renames its
 * unique-work name — or a new worker is added to the boot/refresh set — this test
 * fails until [MAINTENANCE_JOB_NAMES] is updated, so the sheet can never silently stop
 * reporting a job.
 *
 * JUnit 4 + [RobolectricTestRunner] through the project's junit-vintage-engine, with
 * the plain [Application] so the app's heavy init is skipped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MaintenanceJobNamesTest {

    /** The seven workers the sheet reports, each next to the class declaring its WORK_NAME. */
    private val expectedJobNames = linkedMapOf(
        "AutoBackupWorker" to AutoBackupScheduler::class.java,
        "MbBackfillWorker" to MbBackfillWorker::class.java,
        "RewindMonthlyPlaylistWorker" to RewindMonthlyPlaylistWorker::class.java,
        "RewindYearlyPlaylistWorker" to RewindYearlyPlaylistWorker::class.java,
        "RewindPostImportRegenerationWorker" to RewindPostImportRegenerationWorker::class.java,
        "RewindReminderWorker" to RewindReminderWorker::class.java,
        "RewindYearlyReminderWorker" to RewindYearlyReminderWorker::class.java,
    )

    /**
     * Reads the schedule name or the `WORK_NAME` constant of [clazz] by reflection. A `private const val` in a
     * companion object compiles to a `private static final` field on the OUTER class
     * (an object's const val lives on the object class itself); the companion is only
     * probed as a fallback.
     */
    private fun workNameOf(clazz: Class<*>): String {
        val schedule = when (clazz) {
            RewindMonthlyPlaylistWorker::class.java -> RewindPlaylistSchedule.Monthly
            RewindYearlyPlaylistWorker::class.java -> RewindPlaylistSchedule.Yearly
            else -> null
        }
        if (schedule != null) {
            val name = RewindPlaylistSchedule::class.java.getDeclaredField("legacyName")
            name.isAccessible = true
            return name.get(schedule) as String
        }
        val field = runCatching { clazz.getDeclaredField("WORK_NAME") }.getOrElse {
            val companion = clazz.declaredClasses.firstOrNull { it.simpleName == "Companion" }
                ?: error("No WORK_NAME constant found on ${clazz.name}")
            companion.getDeclaredField("WORK_NAME")
        }
        field.isAccessible = true
        return field.get(null) as String
    }

    @Test
    fun everyPinnedNameMatchesTheWorkersOwnWorkNameConstant() {
        for ((name, clazz) in expectedJobNames) {
            assertEquals(
                "${clazz.simpleName} WORK_NAME drifted from MAINTENANCE_JOB_NAMES",
                name,
                workNameOf(clazz),
            )
        }
    }

    @Test
    fun maintenanceJobNamesPinExactlyTheSevenWorkersInOrder() {
        assertEquals(expectedJobNames.keys.toList(), MAINTENANCE_JOB_NAMES)
    }
}
