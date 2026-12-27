package app.n_zik.android.playback.audio

import java.time.Duration
import java.util.concurrent.TimeUnit

import android.os.Looper
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlayerFadeTest {
    @Test
    fun resumeDuringFadeCancelsOnlyTheSupersededPause() {
        val first = mockk<Player>(relaxed = true)
        val second = mockk<Player>(relaxed = true)
        every { first.isPlaying } returns true
        every { second.isPlaying } returns true
        val paused = ShadowChoreographer.isPaused()
        val delay = ShadowChoreographer.getFrameDelay()
        try {
            ShadowChoreographer.setPaused(true)
            ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
            first.fadeOutEffect(300)
            second.fadeOutEffect(300)
            shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
            first.fadeInEffect(300)
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            verify(exactly = 0) { first.pause() }
            verify(exactly = 1) { second.pause() }
            verify { first.volume = GlobalVolume }
        } finally {
            ShadowChoreographer.setFrameDelay(delay)
            ShadowChoreographer.setPaused(paused)
        }
    }
}
