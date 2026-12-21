package app.n_zik.android.feature.maintenance.components

import androidx.work.WorkInfo
import org.junit.Assert.assertEquals
import org.junit.Test

import app.n_zik.android.R

class MaintenanceJobsMappingTest {
    @Test
    fun absentJobsAreQuiet() {
        assertEquals(emptyList<JobSnapshot>(), abnormalJobs(emptyList()))
        assertEquals(
            emptyList<JobSnapshot>(),
            abnormalJobs(listOf(JobSnapshot("W", state = null, runAtStartTime = 0L))),
        )
    }

    @Test
    fun succeededJobsAreOk() {
        assertEquals(
            emptyList<JobSnapshot>(),
            abnormalJobs(listOf(JobSnapshot("W", state = WorkInfo.State.SUCCEEDED, runAtStartTime = 0L))),
        )
    }

    @Test
    fun failedAndCancelledJobsAreTheOnlyAbnormalOnes() {
        val failed = JobSnapshot("FAILED", state = WorkInfo.State.FAILED, runAtStartTime = 0L)
        val cancelled = JobSnapshot("CANCELLED", state = WorkInfo.State.CANCELLED, runAtStartTime = 0L)

        assertEquals(listOf(failed, cancelled), abnormalJobs(listOf(failed, cancelled)))
    }

    @Test
    fun inFlightJobsAreNotAbnormal() {
        // ENQUEUED / BLOCKED / RUNNING are in-flight states, not alarm states (review #3)
        val jobs = listOf(
            JobSnapshot("RUNNING", state = WorkInfo.State.RUNNING, runAtStartTime = 0L),
            JobSnapshot("ENQUEUED", state = WorkInfo.State.ENQUEUED, runAtStartTime = 1L),
            JobSnapshot("BLOCKED", state = WorkInfo.State.BLOCKED, runAtStartTime = 1L),
        )

        assertEquals(emptyList<JobSnapshot>(), abnormalJobs(jobs))
    }

    @Test
    fun workStateMapsToItsDisplayString() {
        assertEquals(R.string.maintenance_migration_done, workStateResId(WorkInfo.State.SUCCEEDED))
        assertEquals(R.string.maintenance_work_failed, workStateResId(WorkInfo.State.FAILED))
        assertEquals(R.string.maintenance_work_running, workStateResId(WorkInfo.State.RUNNING))
        assertEquals(R.string.maintenance_work_pending, workStateResId(WorkInfo.State.ENQUEUED))
        assertEquals(R.string.maintenance_work_cancelled, workStateResId(WorkInfo.State.CANCELLED))
    }

    @Test
    fun jobDetailLinesSortAlphabeticallyAndFlagTheAbnormalOnes() {
        val lines = jobDetailLines(
            listOf(
                JobSnapshot("B", state = WorkInfo.State.FAILED, runAtStartTime = 0L),
                JobSnapshot("A", state = WorkInfo.State.SUCCEEDED, runAtStartTime = 0L),
                JobSnapshot("C", state = WorkInfo.State.CANCELLED, runAtStartTime = 0L),
            ),
        )

        assertEquals(listOf("A", "B", "C"), lines.map { it.name })
        assertEquals(false, lines[0].abnormal)
        assertEquals(R.string.maintenance_migration_done, lines[0].stateResId)
        assertEquals(true, lines[1].abnormal)
        assertEquals(R.string.maintenance_work_failed, lines[1].stateResId)
        assertEquals(true, lines[2].abnormal)
        assertEquals(R.string.maintenance_work_cancelled, lines[2].stateResId)
    }

    @Test
    fun allOkJobsAreNeutralAndANeverEnqueuedJobAnswersNeverRun() {
        val lines = jobDetailLines(
            listOf(
                JobSnapshot("A", state = WorkInfo.State.RUNNING, runAtStartTime = 0L),
                JobSnapshot("B", state = null, runAtStartTime = 0L),
            ),
        )

        assertEquals(2, lines.size)
        assertEquals(false, lines.any { it.abnormal })
        assertEquals(R.string.maintenance_work_running, lines[0].stateResId)
        assertEquals(R.string.maintenance_work_never, lines[1].stateResId)
    }

    @Test
    fun absentOrEmptyJobsAnswerNoLines() {
        assertEquals(emptyList<JobDetailLine>(), jobDetailLines(null))
        assertEquals(emptyList<JobDetailLine>(), jobDetailLines(emptyList()))
    }
}
