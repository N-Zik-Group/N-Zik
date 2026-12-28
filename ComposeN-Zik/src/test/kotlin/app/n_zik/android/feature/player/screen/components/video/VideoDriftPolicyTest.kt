package app.n_zik.android.feature.player.screen.components.video

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class VideoDriftPolicyTest {
    @Test
    fun `automatic seeks require stable recovery before another drift correction`() {
        val policy = VideoDriftPolicy()
        fun seek(now: Long, drift: Long, ready: Boolean = true) = policy.seekFor(now, drift, ready, false, false)

        assertEquals(VideoSeek.None, seek(1_999, 801))
        assertEquals(VideoSeek.None, seek(2_000, 800))
        assertEquals(VideoSeek.None, seek(2_000, 801, false))
        val first = seek(2_000, -801)
        assertEquals(VideoSeek.Automatic, first)
        policy.didSeek(2_000, first)
        assertEquals(VideoSeek.None, seek(4_999, 180))
        assertEquals(VideoSeek.None, seek(5_000, 0, false))
        assertEquals(VideoSeek.None, seek(5_001, 181))
        assertEquals(VideoSeek.None, seek(5_002, 900))
        assertEquals(VideoSeek.None, seek(5_003, -180))
        assertEquals(VideoSeek.Automatic, seek(5_004, 900))
    }

    @Test
    fun `forced and held video alignment use the audio position`() {
        val policy = VideoDriftPolicy()
        assertEquals(VideoSeek.Align, policy.seekFor(0, 0, false, true, false))
        assertEquals(VideoSeek.None, policy.seekFor(100, 0, false, false, true))
        assertEquals(VideoSeek.Align, policy.seekFor(200, 1, false, false, true))
        assertEquals(VideoSeek.Align, policy.seekFor(4_000, 999, true, true, false))
        assertEquals(VideoSeek.Automatic, policy.seekFor(4_000, 999, true, false, true))
        policy.didSeek(4_000, VideoSeek.Align)
        assertEquals(VideoSeek.None, policy.seekFor(5_999, 999, true, false, false))
        assertEquals(VideoSeek.Automatic, policy.seekFor(6_000, 999, true, false, false))
    }

    @Test
    fun `video speed correction ignores small drifts and stays within bounds`() {
        assertEquals(0f, videoSpeedCorrection(800, false))
        assertEquals(0f, videoSpeedCorrection(-80, true))
        assertEquals(0.04f, videoSpeedCorrection(100, true))
        assertEquals(-0.15f, videoSpeedCorrection(-1_000, true))
        assertEquals(0.15f, videoSpeedCorrection(1_000, true))
    }
}
