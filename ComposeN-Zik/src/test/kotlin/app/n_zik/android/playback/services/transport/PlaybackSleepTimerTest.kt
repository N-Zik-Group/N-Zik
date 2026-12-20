package app.n_zik.android.playback.services.transport

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackSleepTimerTest {
    @Test fun `remaining playing time handles speed unknown duration and long tracks`() {
        assertEquals(2_000L, endOfSongRemainingMs(10_000L, 6_000L, 2f))
        assertEquals(8_000L, endOfSongRemainingMs(10_000L, 6_000L, 0.5f))
        assertEquals(0L, endOfSongRemainingMs(-1L, 0L, 1f))
        assertEquals(0L, endOfSongRemainingMs(5L, 8L, 1f))
        assertEquals(3_000_000_000L, endOfSongRemainingMs(3_000_001_000L, 1_000L, 1f))
    }

    @Test fun `one collector observes start cancellation and a new countdown`() = runTest {
        val timer = PlaybackSleepTimer(this)
        val observed = mutableListOf<Long?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            timer.millisLeft.collect { observed.add(it) }
        }

        timer.start(5_000L, { error("Canceled timer expired") }, { error("Canceled timer shut down") })
        advanceTimeBy(1_000L)
        runCurrent()
        timer.cancel()
        timer.start(3_000L, { error("Canceled timer expired") }, { error("Canceled timer shut down") })
        advanceTimeBy(1_000L)
        runCurrent()
        timer.cancel()
        advanceTimeBy(10_000L)

        assertEquals(listOf(null, 5_000L, 4_000L, null, 3_000L, 2_000L, null), observed)
    }

    @Test fun `end of song follows paused buffered accelerated and sought media positions until the actual boundary`() = runTest {
        val timer = PlaybackSleepTimer(this)
        var mediaRemaining = 4_000L
        val events = mutableListOf<String>()
        timer.startAtTrackEnd("first occurrence", mediaRemaining, { mediaRemaining },
            { events.add("expired") }, { events.add("shutdown") })

        advanceTimeBy(8_000L)
        runCurrent()
        assertEquals(4_000L, timer.millisLeft.value)
        mediaRemaining -= 2_000L
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(2_000L, timer.millisLeft.value)
        mediaRemaining = 5_000L
        timer.trackChanged("first occurrence", naturalTransition = false)
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(5_000L, timer.millisLeft.value)
        mediaRemaining = 0L
        advanceTimeBy(1_000L)
        runCurrent()
        assertTrue(events.isEmpty())
        assertFalse(timer.reachedTrackEnd("different occurrence"))
        assertTrue(timer.reachedTrackEnd("first occurrence"))
        runCurrent()
        assertEquals(listOf("expired"), events)
        assertEquals(null, timer.millisLeft.value)
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(listOf("expired", "shutdown"), events)
    }

    @Test fun `skipping cancels the captured occurrence and renewing either mode suppresses stale shutdown`() = runTest {
        val timer = PlaybackSleepTimer(this)
        val events = mutableListOf<String>()
        fun arm(window: String) = timer.startAtTrackEnd(window, 500L, { 500L },
            { events.add(window) }, { events.add("shutdown") })
        arm("first")
        timer.trackChanged("second", naturalTransition = false)
        assertFalse(timer.isArmedForTrackEnd)
        assertEquals(null, timer.millisLeft.value)
        arm("second")
        assertTrue(timer.trackChanged("second", naturalTransition = true))
        runCurrent()
        assertEquals(listOf("second"), events)
        timer.start(1_000L, { events.add("fixed") }, { events.add("old shutdown") })
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(listOf("second", "fixed"), events)
        arm("third")
        advanceTimeBy(2_000L)
        runCurrent()
        assertFalse(timer.reachedTrackEnd("second"))
        timer.cancel()
        assertFalse(timer.reachedTrackEnd("third"))
        assertEquals(listOf("second", "fixed"), events)
    }

    @Test fun `replacing a countdown during shutdown grace prevents stale shutdown`() = runTest {
        val timer = PlaybackSleepTimer(this)
        val events = mutableListOf<String>()
        timer.start(1_000L, { events.add("old expiry") }, { events.add("old shutdown") })
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(listOf("old expiry"), events)
        assertEquals(null, timer.millisLeft.value)

        timer.start(2_000L, { events.add("new expiry") }, { events.add("new shutdown") })
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(listOf("old expiry"), events)
        assertEquals(1_000L, timer.millisLeft.value)
        advanceTimeBy(2_000L)
        runCurrent()

        assertEquals(listOf("old expiry", "new expiry", "new shutdown"), events)
        assertEquals(null, timer.millisLeft.value)
    }
}
