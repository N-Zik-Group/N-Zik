package app.n_zik.android.feature.home.screen.feed.sections

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

class HomeShelfStatesTest {
    @Test
    fun `mixed lists preserve each kind's order and duplicates while ignoring songs and missing entries`() {
        fun browse(id: String) = Innertube.Info(id, NavigationEndpoint.Endpoint.Browse(browseId = id))
        val watch = Innertube.Info("Video", NavigationEndpoint.Endpoint.Watch(videoId = "video"))
        val album = Innertube.AlbumItem(browse("album"), null, null, thumbnail = null)
        val items = listOf(
            album,
            Innertube.ArtistItem(browse("artist"), null, thumbnail = null),
            Innertube.VideoItem(watch, null, null, null, null),
            null,
            Innertube.SongItem(watch, null, null, null, null),
            Innertube.PlaylistItem(browse("playlist"), null, null, false, thumbnail = null),
            Innertube.AlbumItem(browse("another"), null, null, thumbnail = null),
            album,
        )

        val keys = mixedShelfKeys(items)
        assertEquals(listOf("album", "another", "album"), keys.albums)
        assertEquals(listOf("artist"), keys.artists)
        assertEquals(listOf("video"), keys.videos)
        assertEquals(listOf("playlist"), keys.playlists)
        assertEquals(MixedShelfKeys(emptyList(), emptyList(), emptyList(), emptyList()), mixedShelfKeys(emptyList()))
    }
}
