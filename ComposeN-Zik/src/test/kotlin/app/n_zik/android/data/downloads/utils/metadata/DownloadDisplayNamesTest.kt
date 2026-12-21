package app.n_zik.android.data.downloads.utils.metadata

import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import app.n_zik.android.core.media.options.DownloadQualityFormat

class DownloadDisplayNamesTest {
    @Test
    fun `Auto keeps the selected effective quality in the admitted request`() {
        val label = "Artist - Song"
        val token = "12345678-1234-1234-1234-123456789abc"
        val data = encodeDownloadDisplayName(label, token, DownloadQualityFormat.Auto, InnerTubeXAudioQuality.LOW)

        assertEquals(DownloadQualityFormat.Auto, downloadRequestQuality(data))
        assertEquals(InnerTubeXAudioQuality.LOW, downloadRequestEffectiveQuality(data))
        assertEquals(label, downloadDisplayName(data.decodeToString()))
        assertEquals(token, downloadAddToken(data))
        assertNull(downloadRequestEffectiveQuality(encodeDownloadDisplayName(label, token, DownloadQualityFormat.Auto)))
    }

    @Test
    fun `new download requests carry selected quality without changing labels or ownership tokens`() {
        val label = "Artist - Song"
        val token = "12345678-1234-1234-1234-123456789abc"
        DownloadQualityFormat.entries.forEach { quality ->
            val data = encodeDownloadDisplayName(label, token, quality)

            assertEquals(quality, downloadRequestQuality(data))
            assertEquals(token, downloadAddToken(data))
            assertEquals(label, downloadDisplayName(data.decodeToString()))
        }
        val legacy = encodeDownloadDisplayName(label, token)
        assertNull(downloadRequestQuality(legacy))
        assertEquals(token, downloadAddToken(legacy))
    }
}
