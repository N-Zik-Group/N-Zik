package app.n_zik.android.integration.audiobar.waveform

import android.media.AudioFormat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class WaveformExtractorPcmTest {
    @Test
    fun `float and PCM 16 output produce the same amplitude for the same signal`() {
        val pcm16 = ByteBuffer.allocate(4).order(ByteOrder.nativeOrder()).apply {
            putShort(16_384)
            putShort(-16_384)
            flip()
        }
        val pcmFloat = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).apply {
            putFloat(0.5f)
            putFloat(-0.5f)
            flip()
        }

        assertEquals(16_384, waveformPcmRms(pcm16, AudioFormat.ENCODING_PCM_16BIT))
        assertEquals(16_384, waveformPcmRms(pcmFloat, AudioFormat.ENCODING_PCM_FLOAT))
    }

    @Test
    fun `container duration wins and missing metadata can use playback duration`() {
        assertEquals(2_000_000L, waveformDurationUs(2_000_000L, 3_000L))
        assertEquals(3_000_000L, waveformDurationUs(0L, 3_000L))
        assertNull(waveformDurationUs(0L, -1L))
    }

    @Test
    fun `duration hint belongs to the track being decoded`() {
        val player = mockk<Player>()
        every { player.currentMediaItem } returns MediaItem.Builder().setMediaId("current").build()
        every { player.duration } returns 3_000L

        assertEquals(0L, player.waveformDurationHint("previous"))
        assertEquals(3_000L, player.waveformDurationHint("current"))

        every { player.duration } returns C.TIME_UNSET
        assertEquals(0L, player.waveformDurationHint("current"))
    }
}
