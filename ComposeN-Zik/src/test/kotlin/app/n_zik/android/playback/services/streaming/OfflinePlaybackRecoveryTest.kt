package app.n_zik.android.playback.services.streaming

import java.io.IOException
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.playback.services.engine.handleExplicitPlaybackRefusal
import app.n_zik.android.playback.services.engine.playbackLoadBudgetExhausted
import app.n_zik.android.playback.services.engine.shouldWaitForNetwork
import app.n_zik.android.playback.exceptions.ExplicitContentException

@UnstableApi
class OfflinePlaybackRecoveryTest {
    @Test
    fun `automatic loading ends after repeated failures or a long extraction`() {
        assertFalse(playbackLoadBudgetExhausted(1, 200))
        assertFalse(playbackLoadBudgetExhausted(3, 10_000))
        assertTrue(playbackLoadBudgetExhausted(4, 10_000))
        assertTrue(playbackLoadBudgetExhausted(1, 30_000))
    }

    @Test
    fun `local and remote explicit source refusal pauses with a parental warning even when offline`() {
        val player = mockk<Player>(relaxed = true)
        val error = mockk<PlaybackException> {
            every { cause } returns IOException(mockk<ExplicitContentException>(relaxed = true))
        }
        var warnings = 0

        assertFalse(shouldWaitForNetwork(error, networkAvailable = false))
        assertTrue(handleExplicitPlaybackRefusal(error, player) { warnings++ })
        assertEquals(1, warnings)
        verify(exactly = 1) { player.pause() }
        verify(exactly = 0) { player.seekToNextMediaItem() }

        val unrelatedError = mockk<PlaybackException> {
            every { cause } returns IOException("Local file missing")
        }
        assertTrue(shouldWaitForNetwork(unrelatedError, networkAvailable = false))
        assertFalse(handleExplicitPlaybackRefusal(unrelatedError, player) { warnings++ })
        assertEquals(1, warnings)
        verify(exactly = 1) { player.pause() }
    }

    @Test
    fun `a source error reported after a seek cannot target the new window`() {
        val timeline = mockk<Timeline> {
            every { getIndexOfPeriod("failed-period") } returns 0
            every { getIndexOfPeriod("removed-period") } returns -1
            every { getPeriod(0, any()) } answers { secondArg<Timeline.Period>().apply { windowIndex = 0 } }
        }
        val player = mockk<ExoPlayer> {
            every { currentTimeline } returns timeline
            every { currentMediaItemIndex } returns 1
        }

        assertFalse(matchesPlaybackErrorPeriod(player, "failed-period"))
        assertFalse(matchesPlaybackErrorPeriod(player, "removed-period"))
        assertTrue(matchesPlaybackErrorPeriod(player, null))

        every { player.currentMediaItemIndex } returns 0
        assertTrue(matchesPlaybackErrorPeriod(player, "failed-period"))
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `DNS retries on the same connection are bounded and cancel on pause`() = runTest {
        val recovery = OfflinePlaybackRecovery()
        val fixture = FailedPlayback()
        repeat(4) {
            recovery.park(fixture.player, fixture.error)
            assertTrue(recovery.scheduleOnlineRetry(this, { fixture.player }, { true }))
            advanceUntilIdle()
        }

        recovery.park(fixture.player, fixture.error)
        assertFalse(recovery.scheduleOnlineRetry(this, { fixture.player }, { true }))

        recovery.resetOnlineRetry()
        assertTrue(recovery.scheduleOnlineRetry(this, { fixture.player }, { true }))
        every { fixture.player.playWhenReady } returns false
        recovery.cancel()
        advanceUntilIdle()
        verify(exactly = 4) { fixture.player.prepare() }
    }

    @Test
    fun `network restoration prepares the idle failed occurrence only once`() {
        val recovery = OfflinePlaybackRecovery()
        val fixture = FailedPlayback()
        recovery.park(fixture.player, fixture.error)

        recovery.recover(fixture.player)
        recovery.recover(fixture.player)

        verify(exactly = 1) { fixture.player.prepare() }
        verify(exactly = 0) { fixture.player.play() }
        verify(exactly = 0) { fixture.player.seekTo(any<Long>()) }
    }

    @Test
    fun `a changed occurrence or owner consumes the stale recovery without preparing`() {
        val recovery = OfflinePlaybackRecovery()
        val fixture = FailedPlayback()
        val replacement = FailedPlayback()
        recovery.park(fixture.player, fixture.error)
        recovery.recover(replacement.player)
        recovery.recover(fixture.player)

        recovery.park(fixture.player, fixture.error)
        fixture.windowUid = "second-occurrence-of-the-same-track"
        recovery.recover(fixture.player)

        verify(exactly = 0) { fixture.player.prepare() }
        verify(exactly = 0) { replacement.player.prepare() }
    }

    @Test
    fun `pause, a superseding failure, and explicit cancellation each prevent recovery`() {
        val recovery = OfflinePlaybackRecovery()
        val fixture = FailedPlayback()
        recovery.park(fixture.player, fixture.error)
        every { fixture.player.playWhenReady } returns false
        recovery.recover(fixture.player)

        every { fixture.player.playWhenReady } returns true
        recovery.park(fixture.player, fixture.error)
        every { fixture.player.playerError } returns mockk<ExoPlaybackException>()
        recovery.recover(fixture.player)

        every { fixture.player.playerError } returns fixture.error
        recovery.park(fixture.player, fixture.error)
        recovery.cancel()
        recovery.recover(fixture.player)

        verify(exactly = 0) { fixture.player.prepare() }
    }

    @Test
    fun `delayed retry seeks to zero only on the failed occurrence without forcing playback`() {
        val fixture = FailedPlayback()
        val target = requireNotNull(PlaybackRecoveryTarget.capture(fixture.player, fixture.error))
        val replacement = FailedPlayback()
        target.retry(replacement.player, seekToStart = true)
        fixture.windowUid = "second-occurrence-of-the-same-track"
        target.retry(fixture.player, seekToStart = true)

        verify(exactly = 0) { fixture.player.seekTo(any<Int>(), any<Long>()) }
        verify(exactly = 0) { fixture.player.prepare() }
        verify(exactly = 0) { replacement.player.prepare() }

        val current = requireNotNull(PlaybackRecoveryTarget.capture(fixture.player, fixture.error))
        every { fixture.player.playWhenReady } returns false
        current.retry(fixture.player, seekToStart = true)

        verify(exactly = 1) { fixture.player.seekTo(0, 0L) }
        verify(exactly = 1) { fixture.player.prepare() }
        verify(exactly = 0) { fixture.player.play() }
        verify(exactly = 0) { fixture.player.pause() }
    }

    private class FailedPlayback {
        val error = mockk<ExoPlaybackException>()
        var windowUid = "first-occurrence-of-the-same-track"
        private val timeline = mockk<Timeline> {
            every { windowCount } returns 1
            every { getWindow(0, any()) } answers { secondArg<Timeline.Window>().apply { uid = windowUid } }
        }
        val player = mockk<ExoPlayer>(relaxed = true) {
            every { currentTimeline } returns timeline
            every { currentMediaItemIndex } returns 0
            every { playbackState } returns Player.STATE_IDLE
            every { playerError } returns error
            every { playWhenReady } returns true
        }
    }
}
