package app.n_zik.android.playback.services.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackSourceBitDepthTest {
    @Test
    fun `native FLAC exposes its STREAMINFO bit depth`() {
        val info = ByteArray(42)
        byteArrayOf(0x66, 0x4c, 0x61, 0x43, 0, 0, 0, 34).copyInto(info)
        val sampleRate = 44_100
        val packed = (sampleRate shl 12) or (1 shl 9) or (23 shl 4)
        repeat(4) { offset -> info[18 + offset] = (packed shr (24 - offset * 8)).toByte() }
        val track = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_FLAC)
            .setSampleRate(sampleRate).setChannelCount(2).setInitializationData(listOf(info)).build()

        assertEquals(24, track.sourceBitDepth())
        assertNull(track.buildUpon().setInitializationData(listOf(info.copyOf(41))).build().sourceBitDepth())
        assertNull(track.buildUpon().setSampleRate(48_000).build().sourceBitDepth())
    }

    @Test
    fun `every Media3 linear PCM encoding reports its source bit depth`() {
        val encodings = mapOf(
            C.ENCODING_PCM_8BIT to 8,
            C.ENCODING_PCM_16BIT to 16,
            C.ENCODING_PCM_16BIT_BIG_ENDIAN to 16,
            C.ENCODING_PCM_24BIT to 24,
            C.ENCODING_PCM_24BIT_BIG_ENDIAN to 24,
            C.ENCODING_PCM_32BIT to 32,
            C.ENCODING_PCM_32BIT_BIG_ENDIAN to 32,
            C.ENCODING_PCM_FLOAT to 32,
            C.ENCODING_PCM_FLOAT_BIG_ENDIAN to 32,
            C.ENCODING_PCM_DOUBLE to 64,
            C.ENCODING_PCM_DOUBLE_BIG_ENDIAN to 64,
        )
        for ((encoding, expected) in encodings) {
            val track = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(encoding).build()
            assertEquals(expected, track.sourceBitDepth())
        }
    }

    @Test
    fun `PCM input publishes its encoding while Opus AAC and unknown input have no bit depth`() {
        val pcm = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_24BIT).build()
        assertEquals(24, pcm.sourceBitDepth())
        assertEquals(16, pcm.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build().sourceBitDepth())
        assertNull(pcm.buildUpon().setSampleMimeType(MimeTypes.AUDIO_OPUS).build().sourceBitDepth())
        assertNull(pcm.buildUpon().setSampleMimeType(MimeTypes.AUDIO_AAC).build().sourceBitDepth())
        assertNull(pcm.buildUpon().setPcmEncoding(C.ENCODING_INVALID).build().sourceBitDepth())
        val decodedAdpcm = pcm.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setSampleRate(44_100).setChannelCount(1).setAverageBitrate(176_400).build()
        assertNull(decodedAdpcm.sourceBitDepth())
    }
}
