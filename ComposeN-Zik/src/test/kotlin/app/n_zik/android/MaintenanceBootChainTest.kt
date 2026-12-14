package app.n_zik.android

import java.util.concurrent.atomic.AtomicBoolean
import androidx.room.Room
import io.mockk.every
import io.mockk.mockkObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.maintenance.MaintenanceStateStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
internal class MaintenanceBootChainTest : MaintenanceBootChainTestBase() {
    @Test
    fun aFailingPassLeavesNoStateForThisLaunch() {
        seedPersistedState()
        val chainRan = AtomicBoolean(false)
        redirectDatabaseToFailing(chainRan)
        launchApp()

        // The chain is fire-and-forget: wait until it has at least attempted the passes.
        await(20_000, "the boot chain to attempt the passes") { chainRan.get() }

        val dbCleanup = MaintenanceStateStore.readDbCleanup(context)
        assertNull("a failing pass must not write - the wiped state stays absent", dbCleanup)

        val dedup = MaintenanceStateStore.readDedup(context)
        assertNull("a failing pass must not write - the wiped state stays absent", dedup)

        val convergence = MaintenanceStateStore.readConvergence(context)
        assertNull("a failing pass must not write - the wiped state stays absent", convergence)
    }

    @Test
    fun aSuccessfulPassWritesAFreshState() {
        seedPersistedState()
        // An EMPTY in-memory database: all three passes succeed with zero counters.
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries()
            .build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
        launchApp()

        await(30_000, "the boot chain to write all three states") {
            (MaintenanceStateStore.readDbCleanup(context)?.timestamp ?: 0L) > seedTimestamp &&
                (MaintenanceStateStore.readDedup(context)?.timestamp ?: 0L) > seedTimestamp &&
                (MaintenanceStateStore.readConvergence(context)?.timestamp ?: 0L) > seedTimestamp
        }

        val dbCleanup = MaintenanceStateStore.readDbCleanup(context)
        assertNotNull(dbCleanup)
        assertNotEquals("the db-cleanup state must be rewritten by the successful pass", seedTimestamp, checkNotNull(dbCleanup).timestamp)
        assertTrue(dbCleanup.timestamp > seedTimestamp)
        assertEquals("an empty database has nothing to clean", 0, dbCleanup.removed)

        val dedup = MaintenanceStateStore.readDedup(context)
        assertNotNull(dedup)
        assertNotEquals("the dedup state must be rewritten by the successful pass", seedTimestamp, checkNotNull(dedup).timestamp)
        assertEquals("an empty database has no same-name groups", 0, dedup.groups)
        assertTrue("an empty database has no dedup groups to record", dedup.records.isEmpty())

        val convergence = MaintenanceStateStore.readConvergence(context)
        assertNotNull(convergence)
        assertNotEquals("the convergence state must be rewritten by the successful pass", seedTimestamp, checkNotNull(convergence).timestamp)
        assertEquals("an empty database is already converged", 0, convergence.summary.changed)
        assertEquals(0, convergence.summary.unbackedSongs)
    }
}
