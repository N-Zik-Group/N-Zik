package app.n_zik.android.feature.player.menu

import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.data.metadata.EXPLICIT_CLEAR_PREFIX
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.design.items.showsExplicitBadge
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins the local-song slot layout of [PlayerItemMenu] - the pinning tests were
 * deleted when the FFmpeg gate was removed (spec-ffmpeg-extension-module).
 */
class PlayerItemMenuLocalIndexTest {
    @Test
    fun `menu keeps the playback marker on a clean local title unless explicitly cleared`() {
        assertTrue(showsExplicitBadge("Track", true))
        assertTrue(showsExplicitBadge("e:Track", false))
        assertFalse(showsExplicitBadge("Track", false))
        assertFalse(showsExplicitBadge(MODIFIED_PREFIX + EXPLICIT_CLEAR_PREFIX + "Track", true))
    }


    @Test
    fun `local playback starts right after the editMetadata slot`() {
        // 0=info, 1=waves, 2=editMetadata, then playback from 3
        assertEquals(2, LOCAL_PLAYER_PLAYBACK_START - 1)
        assertEquals(3, LOCAL_PLAYER_PLAYBACK_START)
    }

    @Test
    fun `local playback ends before the two navigation buttons`() {
        // 3 fixed slots before playback, 4 playback buttons, then album and artist.
        assertEquals(7, LOCAL_PLAYER_PLAYBACK_START + LOCAL_PLAYER_PLAYBACK_COUNT)
    }

    @Test
    fun `waveform refresh requires complete audio outside a running download`() {
        assertFalse(canRefreshPlayerWaveform(DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED, false))
        assertFalse(canRefreshPlayerWaveform(DownloadedStateMedia.CACHED, true))
        assertTrue(canRefreshPlayerWaveform(DownloadedStateMedia.CACHED, false))
        assertTrue(canRefreshPlayerWaveform(DownloadedStateMedia.DOWNLOADED, false))
    }
}
