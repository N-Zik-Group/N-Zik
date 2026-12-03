package app.n_zik.android.playback.services

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.io.Closeable

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackAudioSourceTest {
    @Test
    fun `a failed cache selection releases the reader for cleanup`() {
        val cache = mockk<Cache>()
        val key = "test-song"
        assertThrows(IOException::class.java) {
            selectWithCacheReader<Closeable>(cache, key) { throw IOException("Metadata is unavailable") }
        }
        assertFalse(StreamingCacheReaders.isReading(cache, key))
        checkNotNull(StreamingCacheReaders.reserveIdle(cache, setOf(key))).close()
    }

    @Test
    fun `a seek cannot replace a pinned representation with another format`() {
        val spec = DataSpec.Builder().setUri("https://media.example/audio").setKey("test-song").build()
        var representation = "Opus"
        var selectedPin: String? = null
        val playerSource = PlaybackAudioSource { request, pinned ->
            selectedPin = pinned?.identity
            PlaybackAudioSource.Selection(ByteArrayDataSource(byteArrayOf(1, 2)), request, "test-song", representation)
        }
        try {
            assertEquals(2L, playerSource.open(spec))
            playerSource.close()
            representation = "AAC"
            assertThrows(IOException::class.java) { playerSource.open(spec.subrange(1)) }
            assertEquals("Opus", selectedPin)
        } finally {
            playerSource.close()
        }
    }

    @Test
    fun `the physical representation supplies the actual sample format and size`() {
        val format = requireNotNull(formatFromRepresentation("test-song", "251|audio/webm; codecs=\"opus\"|5000|42"))
        assertEquals(251, format.itag)
        assertEquals("opus", format.codecs)
        assertEquals(5000L, format.contentLength)
    }
}
