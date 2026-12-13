package app.n_zik.android.utils

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.database.Converters

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackHistorySourceTest {
    @Test
    fun `a shelf keeps the collection and origin through a queue round trip`() {
        val track = MediaItem.Builder().setMediaId("one").build()
            .withHistorySource("favorites", null, null).fromSurface(PlaybackSurface.Home, "Quick access")
        val item = checkNotNull(Converters.mediaItemFromByteArray(Converters.mediaItemToByteArray(track)))
        val event = item.historyEvent("one", 1, 2000, false)
        assertEquals("favorites", event.sourceType)
        assertEquals("Home", event.sourcePage)
        assertEquals("Quick access", event.sourceSection)
        assertNull(item.historyEvent("one", 1, 2000, true).sourcePage)
        assertNull(item.historyEvent("one", 1, 2000, true).sourceSection)
    }

    @Test
    fun `duplicate tracks retain their own origin after a queue round trip`() {
        val track = MediaItem.Builder().setMediaId("s").build().withPlaybackAlbum("detected", "Detected", derived = true)
        val album = track.withHistorySource("album", "album", "Album")
        val playlist = track.withHistorySource("playlist", "1", "Playlist")
        val events = listOf(playlist, album, track).map {
            val restored = checkNotNull(Converters.mediaItemFromByteArray(Converters.mediaItemToByteArray(it)))
            assertEquals("detected", restored.mediaMetadata.extras?.getString("albumId"))
            restored.historyEvent("s", 1, 2, privateSession = false)
        }
        assertEquals(listOf("1", "album", null), events.map { it.sourceId })
        assertEquals(listOf("Playlist", "Album", null), events.map { it.sourceTitle })
        assertNull(playlist.historyEvent("s", 1, 2, privateSession = true).sourceType)
    }
}
