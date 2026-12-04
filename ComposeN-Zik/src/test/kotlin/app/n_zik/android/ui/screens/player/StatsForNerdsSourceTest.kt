package app.n_zik.android.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test
import app.n_zik.android.R
import app.n_zik.android.playback.services.PlaybackSourceType

class StatsForNerdsSourceTest {
    @Test
    fun `known source labels are independent of whether stream client is known`() {
        assertEquals(R.string.storage_breakdown_streamed_audio, playbackSourceLabelResource(PlaybackSourceType.Stream))
        assertEquals(R.string.library_cached_title, playbackSourceLabelResource(PlaybackSourceType.Cached))
        assertEquals(R.string.library_downloaded_title, playbackSourceLabelResource(PlaybackSourceType.Downloaded))
        assertEquals(R.string.library_on_device_title, playbackSourceLabelResource(PlaybackSourceType.OnDevice))
        assertEquals(R.string.audio_quality_format_unknown, playbackSourceLabelResource(null))
    }
}
