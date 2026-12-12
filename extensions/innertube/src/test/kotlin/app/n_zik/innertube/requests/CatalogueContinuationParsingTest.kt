package app.n_zik.innertube.requests

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.innertubeResponseJson
import app.n_zik.innertube.models.NextResponse
import app.n_zik.innertube.models.SearchResponse
import app.n_zik.innertube.utils.from

class CatalogueContinuationParsingTest {
    @Test
    fun `search decodes inline legacy and appended continuations in order`() {
        val first = innertubeResponseJson.decodeFromString<SearchResponse>(
            """{"contents":{"tabbedSearchResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{
                "contents":[{"musicShelfRenderer":{"contents":[${searchSong("song1")},${token("a")}]}}]
            }}}}]}}}""",
        ).toSearchPage(Innertube.SongItem::from)
        assertEquals(listOf("song1"), first?.items?.map { it.key })
        assertEquals("a", first?.continuation)

        val legacy = searchContinuation(
            """{"continuationContents":{"musicShelfContinuation":{"contents":[${searchSong("song2")}],
                "continuations":[{"nextContinuationData":{"continuation":"b"}}]}}}""",
        )
        assertEquals(listOf("song2"), legacy.items?.map { it.key })
        assertEquals("b", legacy.continuation)

        val appended = searchContinuation(
            """{"onResponseReceivedCommands":[
                {"appendContinuationItemsAction":{"continuationItems":[${searchSong("song3")}]}},
                {"appendContinuationItemsAction":{"continuationItems":[${searchSong("song4")},${token("c")}]}}]}""",
        )
        assertEquals(listOf("song3", "song4"), appended.items?.map { it.key })
        assertEquals("c", appended.continuation)

        val terminal = searchContinuation(
            """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[]}}]}""",
        )
        assertEquals(emptyList<String>(), terminal.items?.map { it.key })
        assertNull(terminal.continuation)
        assertThrows(IllegalStateException::class.java) { searchContinuation("""{"responseContext":{}}""") }
    }

    @Test
    fun `up next decodes playlist panel continuation without watch tabs`() {
        val panel = nextContinuation(
            """{"continuationContents":{"playlistPanelContinuation":{"contents":[
                {"playlistPanelVideoRenderer":{"title":{"runs":[{"text":"Track"}]},
                    "navigationEndpoint":{"watchEndpoint":{"videoId":"video1"}}}},
                ${token("next")}],"continuations":[{"nextRadioContinuationData":{"continuation":"legacy"}}]}}}""",
        )
        assertEquals(listOf("video1"), panel.items?.map { it.key })
        assertEquals("next", panel.continuation)

        val legacy = nextContinuation(
            """{"continuationContents":{"playlistPanelContinuation":{"contents":[],
                "continuations":[{"nextRadioContinuationData":{"continuation":"legacy"}}]}}}""",
        )
        assertEquals("legacy", legacy.continuation)

        val terminal = nextContinuation("""{"playlistPanelContinuation":{"contents":[]}}""")
        assertNull(terminal.continuation)
        assertEquals(emptyList<String>(), terminal.items?.map { it.key })
        assertThrows(IllegalStateException::class.java) { nextContinuation("""{"continuationContents":{}}""") }
    }

    private fun searchContinuation(response: String) =
        innertubeResponseJson.decodeFromString<SearchContinuationResponse>(response)
            .toSearchPage(Innertube.SongItem::from)

    private fun nextContinuation(response: String) =
        innertubeResponseJson.decodeFromString<NextResponse>(response).continuationSongsPage()

    private fun searchSong(id: String) =
        """{"musicResponsiveListItemRenderer":{"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{
            "runs":[{"text":"Track","navigationEndpoint":{"watchEndpoint":{"videoId":"$id"}}}]}}}]}}"""

    private fun token(value: String) =
        """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$value"}}}}"""
}
