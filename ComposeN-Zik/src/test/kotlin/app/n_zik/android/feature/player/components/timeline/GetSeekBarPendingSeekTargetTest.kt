package app.n_zik.android.feature.player.components.timeline

import android.app.Application
import androidx.media3.common.C
import io.mockk.every
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.feature.player.components.timeline.GetSeekBarPendingSeekTargetTestBase.Companion.BASE_POSITION_MS
import app.n_zik.android.feature.player.components.timeline.GetSeekBarPendingSeekTargetTestBase.Companion.LIVE_POSITION_MS
import app.n_zik.android.feature.player.components.timeline.GetSeekBarPendingSeekTargetTestBase.Companion.MEDIA_DURATION_MS
import app.n_zik.android.feature.player.components.timeline.GetSeekBarPendingSeekTargetTestBase.Companion.STEP_MS

/** Verifies held seek positions and live skip targets through the actual player controls. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
internal class GetSeekBarPendingSeekTargetTest : GetSeekBarPendingSeekTargetTestBase() {
    @Test
    fun `a skip-button seek is held on the label while the player position is stale`() {
        content()
        // Baseline: the label shows the player position.
        assertLabelPresent("0:30")

        clickForward()
        verify(exactly = 1) { mockPlayer.seekTo(BASE_POSITION_MS + STEP_MS) }

        // The player is still reporting the old position - after several release-effect poll
        // cycles (50 ms) the label must STILL hold the 0:35 target, not snap back to 0:30.
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        assertLabelPresent("0:35")
        assertLabelGone("0:30")
        // The remaining label holds the SAME target (2:45 = 200 s − 0:35), not the stale
        // position's 2:50 - both labels tick together on the held target.
        assertLabelPresent("2:45")
        assertLabelGone("2:50")

        // A second tap accumulates from the HELD target (0:35 → 0:40), not from the stale
        // player position (which would produce 0:35 again).
        clickForward()
        verify(exactly = 1) { mockPlayer.seekTo(BASE_POSITION_MS + 2 * STEP_MS) }
    }

    @Test
    fun `the held seek target releases once the player position converges`() {
        content()
        clickForward()
        verify(exactly = 1) { mockPlayer.seekTo(BASE_POSITION_MS + STEP_MS) }
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        assertLabelPresent("0:35")

        // The player commits the seek: the polled position converges on the held target -
        // the release effect clears the hold (500 ms tolerance, one poll cycle).
        fakePosition = BASE_POSITION_MS + STEP_MS
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.waitForIdle()

        // Proves the RELEASE, not a continued hold: a later position change is shown
        // directly. (If the hold were stuck on 35_000 the label would still read "0:35".)
        fakePosition = BASE_POSITION_MS + 2 * STEP_MS
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.waitForIdle()
        assertLabelPresent("0:40")
        assertLabelGone("0:35")

        // And a fresh tap accumulates from the live position, not a ghost target.
        clickForward()
        verify(exactly = 1) { mockPlayer.seekTo(BASE_POSITION_MS + 3 * STEP_MS) }
    }

    @Test
    fun `a forward tap with an unset duration issues no seek while rewind still clamps`() {
        content(duration = C.TIME_UNSET)
        clickForward()
        // minOf(BASE + STEP, C.TIME_UNSET) is a garbage (negative) target → the
        // `newPosition < 0` guard vetoes it at the UI level; nothing is held either.
        verify(exactly = 0) { mockPlayer.seekTo(any()) }

        // Rewind clamps against 0 - a valid target, so its seek goes through.
        clickRewind()
        verify(exactly = 1) { mockPlayer.seekTo(BASE_POSITION_MS - STEP_MS) }
    }

    @Test
    fun `skip taps compute from the live player position when the composed one is frozen`() {
        content()
        every { mockPlayer.currentPosition } returns LIVE_POSITION_MS

        clickForward()

        verify(exactly = 1) { mockPlayer.seekTo(LIVE_POSITION_MS + STEP_MS) }
        verify(exactly = 0) { mockPlayer.seekTo(BASE_POSITION_MS + STEP_MS) }
    }

    @Test
    fun `the hold releases from the live player position when the polled cache stays stale`() {
        content()
        every { mockPlayer.currentPosition } returns LIVE_POSITION_MS

        clickForward()
        verify(exactly = 1) { mockPlayer.seekTo(LIVE_POSITION_MS + STEP_MS) }
        // Pump so the held target reaches the label. The hold cannot release yet: the live
        // position is still 5_000 ms away from the target (outside the 500 ms tolerance).
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.waitForIdle()
        assertLabelPresent("1:45")

        // The player commits the seek (live position reaches the target) while the polled
        // cache (fakePosition) stays frozen on its stale value.
        every { mockPlayer.currentPosition } returns LIVE_POSITION_MS + STEP_MS
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.waitForIdle()

        assertLabelPresent("0:30")
        assertLabelGone("1:45")
    }

    @Test
    fun `elapsed and remaining labels are computed from the same whole second`() {
        // 30.5 s into a 200.441 s track: elapsed "0:30" and remaining 200 - 30 = "2:50". The
        // former `duration - position` (169 941 ms) read "2:49" - 441 ms out of phase.
        fakePosition = 30_500L
        content(duration = 200_441L)

        assertLabelPresent("0:30")
        assertLabelPresent("2:50")
        assertLabelGone("2:49")
    }

    @Test
    fun `collapsed timeline tracks remaining time and leaves boundary pauses to the service`() {
        content(duration = MEDIA_DURATION_MS, sheetProgress = 0.1f)
        assertLabelPresent("2:50")
        fakePosition = MEDIA_DURATION_MS - 200L
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.waitForIdle()
        assertLabelPresent("3:19")
        assertLabelPresent("0:01")
        verify(exactly = 0) { mockPlayer.pause() }
        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.waitForIdle()
        verify(exactly = 0) { mockPlayer.play() }
    }

}
