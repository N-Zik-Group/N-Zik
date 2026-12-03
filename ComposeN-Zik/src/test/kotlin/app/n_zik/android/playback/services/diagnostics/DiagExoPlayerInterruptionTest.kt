package app.n_zik.android.playback.services.diagnostics

import androidx.media3.exoplayer.ExoPlayer
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DiagExoPlayerInterruptionTest {
    @Test
    fun `pause and seek signal interruption even when the delegate does nothing`() {
        val delegate = mockk<ExoPlayer>(relaxed = true)
        val interrupted = mutableListOf<ExoPlayer>()
        val player = DiagExoPlayer(delegate, onPlaybackInterrupted = { interrupted += it })

        player.play()
        player.playWhenReady = true
        player.pause()
        player.seekTo(1234L)
        player.playWhenReady = false
        player.stop()

        assertEquals(List(4) { player }, interrupted)
    }
}
