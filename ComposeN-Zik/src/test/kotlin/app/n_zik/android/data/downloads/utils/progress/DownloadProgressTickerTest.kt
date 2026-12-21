package app.n_zik.android.data.downloads.utils.progress

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadProgressTickerTest {
    @Test
    fun `a transfer wakes the idle sampler without waiting five seconds`() = runTest {
        val ticker = DownloadProgressTicker()
        val firstSample = async { ticker.awaitNextSample(active = false) }
        runCurrent()
        advanceTimeBy(250L)
        assertFalse(firstSample.isCompleted)

        ticker.onTransferStarted()
        firstSample.await()
        assertEquals(250L, testScheduler.currentTime)

        ticker.awaitNextSample(active = true)
        assertEquals(1_250L, testScheduler.currentTime)
    }
}
