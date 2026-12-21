package app.n_zik.android.components.menu.player

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.models.Song
import app.n_zik.android.utils.media.PlaybackSurface
import app.n_zik.android.utils.media.fromSurface
import app.n_zik.android.utils.media.historyEvent
import app.n_zik.android.utils.media.withHistorySource

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlayerMenuHistoryTest {
    @Test
    fun `menu metadata refresh preserves the originating collection and shelf`() {
        val source = MediaItem.Builder().setMediaId("track").build()
            .withHistorySource("artist", "source", "Artist")
            .fromSurface(PlaybackSurface.Home, "Shelf")
        val item = playerMenuMediaItem(source, Song.makePlaceholder("track").copy(title = "Edited"))
        val event = item.historyEvent("track", 1, 2000, false)
        assertEquals("artist", event.sourceType)
        assertEquals("source", event.sourceId)
        assertEquals("Home", event.sourcePage)
        assertEquals("Shelf", event.sourceSection)
    }
}
