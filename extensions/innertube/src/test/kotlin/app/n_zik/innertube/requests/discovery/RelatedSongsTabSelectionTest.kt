package app.n_zik.innertube.requests.discovery

import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.responses.NextResponse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

import app.n_zik.innertube.requests.playback.findLyricsTabBrowseId

private typealias Tab = NextResponse.Contents.SingleColumnMusicWatchNextResultsRenderer
    .TabbedRenderer.WatchNextTabbedResultsRenderer.Tab

private typealias TabRenderer = NextResponse.Contents.SingleColumnMusicWatchNextResultsRenderer
    .TabbedRenderer.WatchNextTabbedResultsRenderer.Tab.TabRenderer

class RelatedSongsTabSelectionTest {

    private fun tab(browseId: String?, title: String? = null): Tab = Tab(
        tabRenderer = TabRenderer(
            content = null,
            endpoint = browseId?.let {
                NavigationEndpoint(
                    watchEndpoint = null,
                    watchPlaylistEndpoint = null,
                    browseEndpoint = NavigationEndpoint.Endpoint.Browse(browseId = it),
                    searchEndpoint = null,
                )
            },
            title = title,
        )
    )

    @Test
    fun `related page prefers a titleless fourth MPTR tab over legacy targets`() {
        val tabs = listOf(tab(null), tab("by-title", "Related"), tab("by-index"), tab("MPTRfourth"))
        assertEquals("MPTRfourth", findRelatedPageBrowseId(tabs))
        assertEquals("by-title", findRelatedPageBrowseId(tabs.take(3)))
        assertEquals("by-index", findRelatedPageBrowseId(listOf(tab(null), tab(" ", "Related"), tab("by-index"))))
    }

    @Test
    fun `related page ignores missing blank and lyrics targets`() {
        assertNull(findRelatedPageBrowseId(emptyList()))
        assertNull(findRelatedPageBrowseId(listOf(tab(null), tab(null, "Related"), tab(" "))))
        assertNull(findRelatedPageBrowseId(listOf(tab(null), tab(null), tab("MPLYtlyrics"))))
    }

    @Test
    fun `lyrics follow the endpoint and never use a related tab at index one`() {
        val unrelated = listOf(tab(null), tab("MPTRother"))
        assertNull(findLyricsTabBrowseId(unrelated))
        assertEquals("MPLYtnew", findLyricsTabBrowseId(unrelated + tab("MPLYtnew")))
    }

    @Test
    fun `new tab order still selects the MPTR tab even when it is at index 3`() {
        val tabs = listOf(
            tab(browseId = null),        // Up next (no browse endpoint)
            tab(browseId = "aLyrics01"), // Lyrics (inserted at index 1)
            tab(browseId = null),        // Comments (browseId = null)
            tab(browseId = "MPTRt3-abc") // Related
        )
        assertEquals("MPTRt3-abc", findSimilarTabBrowseId(tabs))
    }

    @Test
    fun `legacy tab order still selects the MPTR tab at index 2`() {
        val tabs = listOf(
            tab(browseId = null),        // Up next
            tab(browseId = null),        // Comments
            tab(browseId = "MPTRt2-abc") // Related
        )
        assertEquals("MPTRt2-abc", findSimilarTabBrowseId(tabs))
    }

    @Test
    fun `returns null when no tab has an MPTR browseId`() {
        val tabs = listOf(
            tab(browseId = null),
            tab(browseId = "aLyrics01"),
            tab(browseId = "VLxyz123")
        )
        assertNull(findSimilarTabBrowseId(tabs))
    }

    @Test
    fun `returns null for an empty tab list`() {
        assertNull(findSimilarTabBrowseId(emptyList()))
    }

    @Test
    fun `browseId containing MPTR at a non-leading position is ignored`() {
        val tabs = listOf(
            tab(browseId = null),
            tab(browseId = "VLMPTR123")
        )
        assertNull(findSimilarTabBrowseId(tabs))
    }

    @Test
    fun `the first MPTR tab wins when several are present`() {
        val tabs = listOf(
            tab(browseId = "MPTRt1-first"),
            tab(browseId = null),
            tab(browseId = "MPTRt2-second")
        )
        assertEquals("MPTRt1-first", findSimilarTabBrowseId(tabs))
    }
}
