package app.n_zik.android.feature.search.results.screen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube

class OnlineSearchRequestTest {
    @Test
    fun `list and grid align persisted tags with search filters including playlist variants`() {
        val tabs = listOf(
            "songs" to Innertube.SearchFilter.Song,
            "albums" to Innertube.SearchFilter.Album,
            "artists" to Innertube.SearchFilter.Artist,
            "videos" to Innertube.SearchFilter.Video,
            "playlists" to Innertube.SearchFilter.CommunityPlaylist,
            "featured" to Innertube.SearchFilter.FeaturedPlaylist,
            "podcasts" to Innertube.SearchFilter.Podcast,
        )
        tabs.forEachIndexed { index, (tag, filter) ->
            assertEquals(tag, searchTabName(index))
            assertEquals(filter.value, searchTabParams(index))
        }
        assertEquals("", searchTabName(-1))
        assertEquals("", searchTabParams(tabs.size))
    }
}
