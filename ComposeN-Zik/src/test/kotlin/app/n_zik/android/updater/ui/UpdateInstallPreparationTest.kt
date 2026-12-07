package app.n_zik.android.updater.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateInstallPreparationTest {
    @Test
    fun `backup success installs only the path captured by the first request`() = runTest {
        val result = CompletableDeferred<Boolean>()
        val fixture = Fixture(this) { result.await() }

        fixture.preparation.request("first.apk")
        fixture.preparation.request("second.apk")
        runCurrent()

        assertTrue(fixture.preparation.isBackupRunning)
        assertEquals(1, fixture.backups)
        assertTrue(fixture.installs.isEmpty())
        result.complete(true)
        runCurrent()

        assertEquals(listOf("first.apk"), fixture.installs)
        assertFalse(fixture.preparation.isBackupRunning)
    }

    @Test
    fun `backup failure and exception both report failure without installing`() = runTest {
        val failed = Fixture(this) { false }
        val exception = Fixture(this) { error("Backup write failed") }

        failed.preparation.request("failed.apk")
        exception.preparation.request("exception.apk")
        runCurrent()

        for (fixture in listOf(failed, exception)) {
            assertEquals(1, fixture.failures)
            assertFalse(fixture.preparation.isBackupRunning)
            assertTrue(fixture.installs.isEmpty())
        }
    }

    @Test
    fun `cancel blocks requests until backup cleanup finishes`() = runTest {
        val cleanup = CompletableDeferred<Unit>()
        val fixture = Fixture(this) {
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { cleanup.await() }
            }
        }

        fixture.preparation.request("cancelled.apk")
        runCurrent()
        fixture.preparation.cancelBackup()
        fixture.preparation.cancelBackup()
        fixture.requiresBackup = false
        fixture.preparation.request("during-cleanup.apk")

        assertFalse(fixture.preparation.isBackupRunning)
        assertEquals(1, fixture.cancellations)
        assertNull(fixture.preparation.confirmation)

        cleanup.complete(Unit)
        runCurrent()
        fixture.preparation.request("after-cleanup.apk")

        assertEquals("after-cleanup.apk", fixture.preparation.confirmation?.apkPath)
        assertEquals(1, fixture.backups)
        assertEquals(0, fixture.failures)
        assertTrue(fixture.installs.isEmpty())
    }

    @Test
    fun `leaving the screen cancels preparation even if backup returns success`() = runTest {
        val result = CompletableDeferred<Boolean>()
        val fixture = Fixture(this) { withContext(NonCancellable) { result.await() } }

        fixture.preparation.request("leaving.apk")
        runCurrent()
        fixture.preparation.dispose()
        result.complete(true)
        runCurrent()

        assertFalse(fixture.preparation.isBackupRunning)
        assertEquals(0, fixture.cancellations)
        assertEquals(0, fixture.failures)
        assertTrue(fixture.installs.isEmpty())
    }

    @Test
    fun `only the current warning can confirm its captured path once`() = runTest {
        val fixture = Fixture(this) { true }
        fixture.requiresBackup = false

        fixture.preparation.request("old.apk")
        val staleWarning = requireNotNull(fixture.preparation.confirmation)
        fixture.preparation.request("new.apk")
        val dismissedWarning = requireNotNull(fixture.preparation.confirmation)
        fixture.preparation.dismiss(staleWarning)
        fixture.preparation.confirm(staleWarning)
        fixture.preparation.dismiss(dismissedWarning)
        assertNull(fixture.preparation.confirmation)
        assertTrue(fixture.installs.isEmpty())

        fixture.preparation.request("new.apk")
        val warning = requireNotNull(fixture.preparation.confirmation)
        fixture.preparation.confirm(dismissedWarning)
        fixture.preparation.confirm(warning)
        fixture.preparation.confirm(warning)

        assertEquals(listOf("new.apk"), fixture.installs)
        assertNull(fixture.preparation.confirmation)
        assertEquals(0, fixture.backups)

        fixture.preparation.request("left.apk")
        val warningOnExit = requireNotNull(fixture.preparation.confirmation)
        fixture.preparation.dispose()
        fixture.preparation.confirm(warningOnExit)
        assertEquals(listOf("new.apk"), fixture.installs)
    }

    private class Fixture(scope: CoroutineScope, backup: suspend () -> Boolean) {
        var requiresBackup = true
        var backups = 0
        var failures = 0
        var cancellations = 0
        val installs = mutableListOf<String>()
        val preparation = UpdateInstallPreparation(
            scope = scope,
            backupRequired = { requiresBackup },
            backup = {
                backups++
                backup()
            },
            install = { installs.add(it) },
            onBackupFailure = { failures++ },
            onBackupCancelled = { cancellations++ },
        )
    }
}
