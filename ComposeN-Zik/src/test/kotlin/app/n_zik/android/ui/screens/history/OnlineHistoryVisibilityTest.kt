package app.n_zik.android.ui.screens.history

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

import app.n_zik.android.EXPLICIT_CLEAR_PREFIX
import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.models.Song

@RunWith(RobolectricTestRunner::class)
class OnlineHistoryVisibilityTest {
    @Test
    fun `parental history waits for Room and honors explicit and cleared overrides`() {
        fun track(title: String) = MediaItem.Builder().setMediaId("track")
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build()).build()
        fun stored(title: String) = mapOf("track" to Song.makePlaceholder("track").copy(title = title))
        val clean = track("Clean")
        val explicit = track("E:Remote")
        assertFalse(clean.visibleInOnlineHistory(true, null))
        assertTrue(clean.visibleInOnlineHistory(false, null))
        assertTrue(clean.visibleInOnlineHistory(true, emptyMap()))
        assertFalse(clean.visibleInOnlineHistory(true, stored("modified:e:Local")))
        assertFalse(explicit.visibleInOnlineHistory(true, stored("Unmarked")))
        assertTrue(explicit.visibleInOnlineHistory(true, stored(MODIFIED_PREFIX + EXPLICIT_CLEAR_PREFIX + "Local")))
    }
}
