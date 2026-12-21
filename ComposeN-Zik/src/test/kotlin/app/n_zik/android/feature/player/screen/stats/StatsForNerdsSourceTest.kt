package app.n_zik.android.feature.player.screen.stats

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import app.n_zik.android.R
import app.n_zik.android.playback.services.streaming.PlaybackSourceType

class StatsForNerdsSourceTest {
    @Test
    fun `only complete cache reports one hundred percent`() {
        assertEquals(99, cacheProgressPercent(996, 1000))
        assertEquals(99, cacheProgressPercent(Long.MAX_VALUE - 1, Long.MAX_VALUE))
        assertEquals(100, cacheProgressPercent(1000, 1000))
        assertEquals(0, cacheProgressPercent(0, 0))
    }

    @Test
    fun `known source labels are independent of whether stream client is known`() {
        assertEquals(R.string.storage_breakdown_streamed_audio, playbackSourceLabelResource(PlaybackSourceType.Stream))
        assertEquals(R.string.library_cached_title, playbackSourceLabelResource(PlaybackSourceType.Cached))
        assertEquals(R.string.library_downloaded_title, playbackSourceLabelResource(PlaybackSourceType.Downloaded))
        assertEquals(R.string.library_on_device_title, playbackSourceLabelResource(PlaybackSourceType.OnDevice))
        assertEquals(R.string.audio_quality_format_unknown, playbackSourceLabelResource(null))
    }
    @Test
    fun `streaming client is shown only for the selected streaming source`() {
        assertEquals("WEB_REMIX", streamClientDisplayValue(PlaybackSourceType.Stream, "WEB_REMIX", "Unknown"))
        assertEquals("Unknown", streamClientDisplayValue(PlaybackSourceType.Stream, " ", "Unknown"))
        assertNull(streamClientDisplayValue(PlaybackSourceType.Cached, "WEB_REMIX", "Unknown"))
        assertNull(streamClientDisplayValue(PlaybackSourceType.Downloaded, "WEB_REMIX", "Unknown"))
        assertNull(streamClientDisplayValue(PlaybackSourceType.OnDevice, "WEB_REMIX", "Unknown"))
        assertNull(streamClientDisplayValue(null, null, "Unknown"))
    }

    @Test
    fun `fractional sample rates retain exact decimal digits in the display locale`() {
        assertEquals("44.1", fractionalKilohertz(44_100, Locale.US))
        assertEquals("44,1", fractionalKilohertz(44_100, Locale.FRANCE))
        assertEquals("22.051", fractionalKilohertz(22_051, Locale.US))
    }
}
