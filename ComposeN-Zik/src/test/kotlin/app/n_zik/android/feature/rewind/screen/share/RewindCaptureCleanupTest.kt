package app.n_zik.android.feature.rewind.screen.share

import app.n_zik.android.data.profiles.cleanup.isExpiredRewindCapture
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RewindCaptureCleanupTest {
    @get:Rule val cache = TemporaryFolder()

    @Test
    fun `cleanup waits for an active export and classifies only expired captures`() = runTest {
        val shareDir = cache.newFolder("shared_rewind")
        val now = System.currentTimeMillis()
        val cutoff = now - 24L * 60 * 60 * 1_000
        val expired = File(shareDir, "NZik_Rewind_GLOBAL_16.png").apply {
            writeText("export source")
            assertTrue(setLastModified(cutoff - 1))
        }
        val atCutoff = File(shareDir, "NZik_Rewind_2026_03_02.png").apply {
            writeText("recent")
            assertTrue(setLastModified(cutoff))
        }

        val unrelated = File(shareDir, "other.png").apply {
            writeText("keep")
            assertTrue(setLastModified(cutoff - 1))
        }
        var entered = false
        val cleanup = withRewindCaptures {
            launch(start = CoroutineStart.UNDISPATCHED) {
                withRewindCaptures {
                    entered = true
                    assertTrue(isExpiredRewindCapture(expired, now))
                    assertFalse(isExpiredRewindCapture(atCutoff, now))
                    assertFalse(isExpiredRewindCapture(unrelated, now))
                }
            }.also { assertFalse(entered) }
        }
        cleanup.join()
        assertTrue(entered)
    }
}
