package app.n_zik.android.playback.services.transport

import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrackBoundaryPauseTest {
    @Test
    fun `crossfade and guest lock take precedence over the local gap`() {
        assertEquals(5000L, trackBoundaryPauseMs(5000L, crossfadeEnabled = false, guestLocked = false))
        assertEquals(0L, trackBoundaryPauseMs(5000L, crossfadeEnabled = true, guestLocked = false))
        assertEquals(0L, trackBoundaryPauseMs(5000L, crossfadeEnabled = false, guestLocked = true))
    }

    @Test
    fun `resume runs once when the gap expires`() = runTest {
        val pause = TrackBoundaryPause(this)
        var resumes = 0
        pause.schedule(5000L) { resumes++ }

        advanceTimeBy(5000L)
        assertEquals(0, resumes)
        runCurrent()
        assertEquals(1, resumes)
        advanceTimeBy(5000L)
        assertEquals(1, resumes)
    }

    @Test
    fun `cancellation drops a pending resume and a new boundary replaces an old one`() = runTest {
        val pause = TrackBoundaryPause(this)
        val resumed = mutableListOf<String>()
        pause.schedule(5000L) { resumed.add("cancelled") }
        runCurrent()
        pause.cancel()
        pause.schedule(5000L) { resumed.add("replaced") }
        advanceTimeBy(2000L)
        pause.schedule(5000L) { resumed.add("current") }
        advanceTimeBy(5000L)
        runCurrent()
        assertEquals(listOf("current"), resumed)
    }

    @Test
    fun `repeat one has a boundary even without a next track`() = runTest {
        val pause = TrackBoundaryPause(this)
        val player = mockk<ExoPlayer>(relaxed = true) {
            every { currentMediaItemIndex } returns 0
            every { nextMediaItemIndex } returns -1
            every { mediaItemCount } returns 1
            every { repeatMode } returns Player.REPEAT_MODE_ONE
        }

        pause.refresh(player, isSleepTimerArmed = { false }) { 500L }
        verify(exactly = 1) { player.pauseAtEndOfMediaItems = true }
    }

    @Test
    fun `armed sleep timer pauses an empty queue without reading the local gap`() = runTest {
        val pause = TrackBoundaryPause(this)
        val player = mockk<ExoPlayer>(relaxed = true)
        pause.refresh(player, isSleepTimerArmed = { true }) { error("Unexpected gap read") }
        verify(exactly = 1) { player.pauseAtEndOfMediaItems = true }
    }

    @Test
    fun `delayed resume checks timeline identity and current owner again`() = runTest {
        val pause = TrackBoundaryPause(this)
        var nextUid = "B"
        var ownsPlayer = true
        val timeline = mockk<Timeline> {
            every { windowCount } returns 2
            every { getWindow(any(), any()) } answers {
                secondArg<Timeline.Window>().apply { uid = if (firstArg<Int>() == 0) "A" else nextUid }
            }
        }
        val player = mockk<ExoPlayer>(relaxed = true) {
            every { currentTimeline } returns timeline
            every { currentMediaItemIndex } returns 0
            every { nextMediaItemIndex } returns 1
            every { repeatMode } returns Player.REPEAT_MODE_OFF
            every { playbackState } returns Player.STATE_READY
            every { playerError } returns null
        }

        pause.scheduleResume(player, pauseMs = { 500L }) { ownsPlayer }
        nextUid = "C"
        advanceTimeBy(500L)
        runCurrent()
        pause.scheduleResume(player, pauseMs = { 500L }) { ownsPlayer }
        ownsPlayer = false
        advanceTimeBy(500L)
        runCurrent()
        verify(exactly = 0) { player.play() }

        ownsPlayer = true
        pause.scheduleResume(player, pauseMs = { 500L }) { ownsPlayer }
        advanceTimeBy(500L)
        runCurrent()
        verify(exactly = 1) { player.play() }
    }
}
