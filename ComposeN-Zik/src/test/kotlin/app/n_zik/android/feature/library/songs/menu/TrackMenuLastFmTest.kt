package app.n_zik.android.feature.library.songs.menu

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TrackMenuLastFmTest {
    @Test
    fun `only an online remote track with active scrobbling and credentials exposes both actions`() {
        assertTrue(trackMenuLastFmVisible(false, false, true, true, true))
        assertFalse(trackMenuLastFmVisible(true, false, true, true, true))
        assertFalse(trackMenuLastFmVisible(false, true, true, true, true))
        assertFalse(trackMenuLastFmVisible(false, false, false, true, true))
        assertFalse(trackMenuLastFmVisible(false, false, true, false, true))
        assertFalse(trackMenuLastFmVisible(false, false, true, true, false))
    }
}
