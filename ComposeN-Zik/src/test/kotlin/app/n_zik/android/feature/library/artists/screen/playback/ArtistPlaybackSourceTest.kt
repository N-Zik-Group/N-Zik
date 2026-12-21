package app.n_zik.android.feature.library.artists.screen.playback

import androidx.media3.common.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.media.historyEvent

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ArtistPlaybackSourceTest {
    @Test
    fun `video endpoint preserves the actual artist without leaking to another shelf or private session`() {
        val origin = ArtistPlaybackSource("artist-id", "Name", "cover").videoOrigin("videos")
        assertNull(ArtistPlaybackSource.fromVideoOrigin(origin, "other"))
        val source = requireNotNull(ArtistPlaybackSource.fromVideoOrigin(origin, "videos"))
        val item = source.tag(MediaItem.Builder().setMediaId("track").build())
        val event = item.historyEvent("track", 1, 2000, privateSession = false)
        assertEquals("artist", event.sourceType)
        assertEquals("artist-id", event.sourceId)
        assertEquals("Name", event.sourceTitle)
        assertEquals("cover", event.sourceThumbnail)
        assertNull(item.historyEvent("track", 1, 2000, privateSession = true).sourceId)
    }
}
