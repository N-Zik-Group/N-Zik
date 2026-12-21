package app.n_zik.android.feature.player.components.timeline

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.feature.player.components.miniplayer.MiniPlayerProgressSample
import app.n_zik.android.playback.controls.LocalPlaybackPositionClock
import app.n_zik.android.playback.controls.PlaybackPositionClock
import app.n_zik.android.playback.controls.playbackPositionClock
import app.n_zik.android.playback.controls.positionAndDurationState
import app.n_zik.android.playback.controls.rememberPlaybackPositionClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
internal class PositionAndDurationStateTest : PositionAndDurationStateTestBase() {
    @Test
    fun `follows the live player position across a track change with no listener callback`() {
        content()
        assertEquals(53_795L to 241_661L, state.value)

        // Track change + seek on the new track: no READY / transition callback is delivered
        // (the old poller's latch would have kept the previous track's 53 795 ms).
        livePosition = 2_976L
        liveDuration = 247_441L
        tick()
        assertEquals(2_976L to 247_441L, state.value)

        livePosition = 56_030L
        tick()
        assertEquals(56_030L to 247_441L, state.value)
    }

    @Test
    fun `the cache follows live playback unconditionally - no visibility gate`() {
        content()
        assertEquals(53_795L to 241_661L, state.value)

        livePosition = 54_000L
        tick()
        assertEquals(54_000L to 241_661L, state.value)

        livePosition = 55_000L
        tick()
        assertEquals(55_000L to 241_661L, state.value)
    }

    @Test
    fun `the poll keeps the cached duration while the player duration is unset`() {
        content()
        assertEquals(53_795L to 241_661L, state.value)

        livePosition = 2_976L
        liveDuration = C.TIME_UNSET
        tick()
        assertEquals(2_976L to 241_661L, state.value)

        liveDuration = 247_441L
        tick()
        assertEquals(2_976L to 247_441L, state.value)
    }

    @Test
    fun `a media item transition re-anchors the cache instantly - no poll tick needed`() {
        every { player.addListener(capture(listenerSlot)) } just Runs
        content()

        livePosition = 2_976L
        liveDuration = 247_441L
        listenerSlot.captured.onMediaItemTransition(
            MediaItem.Builder().setMediaId("newTrack").build(),
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK,
        )

        // R1: the event write lands before the next poll tick. The previous implementation keeps the previously
        // cached duration so the slider range does not jump while the stream resolves.
        assertEquals(2_976L to 241_661L, state.value)
    }

    @Test
    fun `a committed seek re-anchors the cache instantly - no poll tick needed`() {
        every { player.addListener(capture(listenerSlot)) } just Runs
        content()

        livePosition = 56_030L
        liveDuration = 247_441L
        listenerSlot.captured.onPositionDiscontinuity(
            posInfo(2_976L),
            posInfo(56_030L),
            Player.DISCONTINUITY_REASON_SEEK,
        )

        assertEquals(56_030L to 247_441L, state.value)
    }

    @Test
    fun `non-seek discontinuities do not re-anchor the cache`() {
        every { player.addListener(capture(listenerSlot)) } just Runs
        content()

        // A REMOVE discontinuity (queue change handled elsewhere) is not a seek: the cache
        // must not be rewritten from a position that does not correspond to a seek commit.
        livePosition = 56_030L
        listenerSlot.captured.onPositionDiscontinuity(
            posInfo(2_976L),
            posInfo(56_030L),
            Player.DISCONTINUITY_REASON_REMOVE,
        )

        assertEquals(53_795L to 241_661L, state.value)
    }

    @Test
    fun `the cache re-seeds live when the player instance changes`() {
        val playerState = mutableStateOf(player)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            state = playerState.value.positionAndDurationState()
        }
        composeRule.waitForIdle()

        val nextPlayer = mockk<Player>(relaxed = true)
        every { nextPlayer.currentPosition } returns 77_000L
        every { nextPlayer.duration } returns 180_000L
        playerState.value = nextPlayer
        // Two short advances (measured: the snapshot-flip recomposition lands on the second
        // clock advance in this harness).
        composeRule.mainClock.advanceTimeBy(30)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(30)
        composeRule.waitForIdle()

        assertEquals(77_000L to 180_000L, state.value)
    }

    @Test
    fun `the event listener is unregistered when the composition is disposed`() {
        val show = mutableStateOf(true)
        every { player.addListener(capture(listenerSlot)) } just Runs
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            if (show.value) {
                state = player.positionAndDurationState()
            }
        }
        composeRule.waitForIdle()
        val captured = listenerSlot.captured

        show.value = false
        // Two short advances (measured: the snapshot-flip recomposition lands on the second
        // clock advance in this harness) so the disposal runs.
        composeRule.mainClock.advanceTimeBy(30)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(30)
        composeRule.waitForIdle()

        verify(exactly = 1) { player.removeListener(captured) }
    }

    @Test
    fun `a standalone playback clock interpolates and caps the lyrics position`() {
        every { player.isPlaying } returns true
        every { player.playbackParameters } returns PlaybackParameters(2f)
        liveDuration = livePosition + 50L
        composeRule.mainClock.autoAdvance = false
        lateinit var clock: PlaybackPositionClock
        composeRule.setContent { clock = player.playbackPositionClock() }

        composeRule.runOnIdle {
            clock.publish()
            SystemClock.sleep(20L)
            assertEquals(livePosition + 40L, clock.estimatedPositionMs())
            SystemClock.sleep(10L)
            assertEquals(liveDuration, clock.estimatedPositionMs())
        }
    }

    @Test
    fun `main player and mini player consume one playback listener and sample`() {
        lateinit var main: State<Pair<Long, Long>>
        lateinit var dock: State<MiniPlayerProgressSample>
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val clock = player.rememberPlaybackPositionClock()
            CompositionLocalProvider(LocalPlaybackPositionClock provides clock) {
                main = player.positionAndDurationState()
                dock = player.playbackPositionClock().sample
            }
        }
        verify(exactly = 1) { player.addListener(any()) }
        livePosition = 8_500L
        liveDuration = C.TIME_UNSET
        tick()
        assertEquals(8_500L to 241_661L, main.value)
        assertEquals(8_500L, dock.value.positionMs)
        assertEquals(C.TIME_UNSET, dock.value.durationMs)
    }
}
