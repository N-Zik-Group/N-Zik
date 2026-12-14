package app.n_zik.innertube.requests

import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.innertubeResponseJson
import app.n_zik.innertube.models.getContinuation
import app.n_zik.innertube.models.MusicShelfRenderer
import app.n_zik.innertube.models.NextResponse
import app.n_zik.innertube.models.SearchResponse
import app.n_zik.innertube.utils.from

class CatalogueContinuationParsingTest {
    @Test
    fun `up next preserves primary occurrences and reads only actionable radio filters`() {
        val wrapped = """{"playlistPanelVideoWrapperRenderer":{"primaryRenderer":{
            "playlistPanelVideoRenderer":{"videoId":"b"}}}}"""
        val response = innertubeResponseJson.decodeFromString<NextResponse>(
            """{"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{
                "watchNextTabbedResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"musicQueueRenderer":{
                    "subHeaderChipCloud":{"chipCloudRenderer":{"chips":[{},{"chipCloudChipRenderer":{
                        "text":{"runs":[{"text":"Fresh"}]},"isSelected":true,
                        "navigationEndpoint":{"queueUpdateCommand":{"fetchContentsCommand":{
                            "watchEndpoint":{"playlistId":"RDmix","params":"p"}}}}
                    }}]}},
                    "content":{"playlistPanelRenderer":{"playlistId":"RDmix","contents":[
                        {"playlistPanelVideoRenderer":{"navigationEndpoint":{"watchEndpoint":{"videoId":"a"}}}},
                        $wrapped,$wrapped,${token("after")}
                    ]}}
                }}}}]}
            }}}}""",
        )
        val slice = response.continuationSongsPage()
        assertEquals(listOf("a", "b", "b"), slice.items.map { it.key })
        assertEquals(listOf("after"), slice.tokens)
        val filters = response.initialQueue("RDmix")?.radioFilters()
        assertEquals(listOf(Innertube.RadioFilter("RDmix:p", "Fresh", "RDmix", "p", true)), filters)
    }

    @Test
    fun `filtered direct sections and nested shelves preserve items and cursors`() {
        val shelf = """{"musicShelfRenderer":{"contents":[${searchSong("song")},${token("a")}]}}"""
        val nested = """{"itemSectionRenderer":{"contents":[{},$shelf]}}"""
        for (row in listOf(shelf, nested)) {
            val section = """{"contents":[$row]}"""
            val page = innertubeResponseJson.decodeFromString<SearchResponse>(
                """{"contents":{"sectionListRenderer":$section}}""",
            ).toSearchPage(Innertube.SongItem::from, "songs")
            assertEquals(listOf("song"), page?.items?.map { it.key })
            assertEquals(listOf("a"), page?.tokens)
            val more = searchContinuation("""{"continuationContents":{"sectionListContinuation":$section}}""")
            assertEquals(listOf("song"), more.items.map { it.key })
            assertEquals(listOf("a"), more.tokens)
        }
    }

    @Test
    fun `search decodes inline legacy and appended continuations in order`() {
        val first = innertubeResponseJson.decodeFromString<SearchResponse>(
            """{"contents":{"tabbedSearchResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{
                "contents":[{"musicShelfRenderer":{"contents":[${searchSong("song1")},${token("a")}]}}]
            }}}}]}}}""",
        ).toSearchPage(Innertube.SongItem::from)
        assertEquals(listOf("song1"), first?.items?.map { it.key })
        assertEquals("a", first?.tokens?.singleOrNull())

        val legacy = searchContinuation(
            """{"continuationContents":{"musicShelfContinuation":{"contents":[${searchSong("song2")}],
                "continuations":[{"nextContinuationData":{"continuation":"b"}}]}}}""",
        )
        assertEquals(listOf("song2"), legacy.items.map { it.key })
        assertEquals("b", legacy.tokens.singleOrNull())

        val appended = searchContinuation(
            """{"onResponseReceivedCommands":[
                {"appendContinuationItemsAction":{"continuationItems":[${searchSong("song3")}]}},
                {"appendContinuationItemsAction":{"continuationItems":[${searchSong("song4")},${token("c")}]}}]}""",
        )
        assertEquals(listOf("song3", "song4"), appended.items.map { it.key })
        assertEquals("c", appended.tokens.singleOrNull())

        val terminal = searchContinuation(
            """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[]}}]}""",
        )
        assertEquals(emptyList<String>(), terminal.items.map { it.key })
        assertNull(terminal.tokens.singleOrNull())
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
        assertEquals(listOf("video1"), panel.items.map { it.key })
        assertEquals("next", panel.tokens.singleOrNull())

        val legacy = nextContinuation(
            """{"continuationContents":{"playlistPanelContinuation":{"contents":[],
                "continuations":[{"nextRadioContinuationData":{"continuation":"legacy"}}]}}}""",
        )
        assertEquals("legacy", legacy.tokens.singleOrNull())

        val terminal = nextContinuation("""{"playlistPanelContinuation":{"contents":[]}}""")
        assertNull(terminal.tokens.singleOrNull())
        assertEquals(emptyList<String>(), terminal.items.map { it.key })
        assertThrows(IllegalStateException::class.java) { nextContinuation("""{"continuationContents":{}}""") }
    }

    @Test
    fun `matching search shelves and section retain ordered independent cursors`() {
        val slice = searchContinuation(
            """{"continuationContents":{"sectionListContinuation":{"contents":[
                {"musicShelfRenderer":{"contents":[${searchSong("song1")},${token(" ")},${token("a")}]}},
                {"musicShelfRenderer":{"contents":[${searchSong("song2")},${token("b")}]}}],
                "continuations":[{},{"nextContinuationData":{"continuation":"section"}}]}}}""",
        )
        assertEquals(listOf("song1", "song2"), slice.items.map { it.key })
        val cursor = CatalogueCursor(search = true)
        val first = requireNotNull(cursor.page(slice).continuation)
        val pending = cursor.decode(first)
        assertEquals(listOf("a", "b", "section"), pending.tokens)
        val terminal = searchContinuation("""{"continuationContents":{"musicShelfContinuation":{"contents":[]}}}""")
        assertEquals(listOf("b", "section"), cursor.decode(requireNotNull(cursor.page(terminal, pending).continuation)).tokens)
        assertThrows(CancellationException::class.java) { CatalogueCursor(search = false).decode(first) }
    }

    @Test
    fun `unavailable matching songs keep the next search cursor`() {
        val response = innertubeResponseJson.decodeFromString<SearchContinuationResponse>(
            """{"continuationContents":{"musicShelfContinuation":{"contents":[${searchSong("unavailable")},${token("more")}],
                "bottomEndpoint":{"searchEndpoint":{"query":"q","params":"songs="}}}}}""",
        )
        val slice = response.toSearchPage<Innertube.SongItem>({ null }, "songs%3D")
        assertEquals(emptyList<Innertube.SongItem>(), slice.items)
        assertEquals(listOf("more"), slice.tokens)
    }

    @Test
    fun `processed tokens cannot displace siblings or cycle through changing branches`() {
        val cursor = CatalogueCursor(search = true)
        fun slice(vararg tokens: String) = CatalogueSlice<Innertube.SongItem>(emptyList(), tokens.toList())
        val first = cursor.decode(requireNotNull(cursor.page(slice("used-token", "b")).continuation))
        val encoded = requireNotNull(cursor.page(slice("used-token", "c"), first).continuation)
        assertEquals(false, encoded.contains("used-token"))
        val second = cursor.decode(encoded)
        assertEquals(listOf("b", "c"), second.tokens)
        val third = cursor.decode(requireNotNull(cursor.page(slice("used-token", "b", "d"), second).continuation))
        assertEquals(listOf("c", "d"), third.tokens)
        val last = cursor.decode(requireNotNull(cursor.page(slice("b"), third).continuation))
        assertEquals(last, cursor.decode(requireNotNull(cursor.page(slice("c", "d"), last).continuation)))
        assertNull(cursor.page(slice(), last).continuation)
    }

    @Test
    fun `up next exposes a terminal cycle after visiting the pending sibling`() {
        val cursor = CatalogueCursor(search = false)
        fun slice(vararg tokens: String) = CatalogueSlice<Innertube.SongItem>(emptyList(), tokens.toList())
        val first = cursor.decode(requireNotNull(cursor.page(slice("a", "b")).continuation))
        val next = requireNotNull(cursor.page(slice("a"), first).continuation)
        assertEquals(listOf("b"), cursor.decode(next).tokens)
        assertEquals(next, cursor.page(slice("b"), cursor.decode(next)).continuation)
    }

    @Test
    fun `long searches do not carry the full history in every cursor`() {
        val cursor = CatalogueCursor(search = true)
        var previous: CataloguePosition? = null
        repeat(256) { index ->
            val slice = CatalogueSlice<Innertube.SongItem>(emptyList(), listOf("token-$index"))
            val value = requireNotNull(cursor.page(slice, previous).continuation)
            check(value.length < 1_200)
            previous = cursor.decode(value)
        }
    }

    @Test
    fun `mixed unknown rows cannot turn into a successful partial result`() {
        assertThrows(IllegalStateException::class.java) {
            searchContinuation("""{"continuationContents":{"musicShelfContinuation":{"contents":[${searchSong("a")},{}]}}}""")
        }
        assertThrows(IllegalStateException::class.java) {
            nextContinuation("""{"playlistPanelContinuation":{"contents":[{},${token("next")}]}}""")
        }
        val panel = nextContinuation(
            """{"playlistPanelContinuation":{"contents":[${token(" ")},${token("a")},${token("b")}]}}""",
        )
        assertEquals(listOf("a", "b"), panel.tokens)
    }

    @Test
    fun `filter and queue identity stay bound to the continuation`() {
        val response = innertubeResponseJson.decodeFromString<SearchResponse>(
            """{"contents":{"tabbedSearchResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{
                "contents":[{"musicShelfRenderer":{"contents":[${searchSong("song")},${token("a")}],
                    "bottomEndpoint":{"searchEndpoint":{"query":"q","params":"songs="}}}},
                    {"musicShelfRenderer":{"contents":[${searchSong("video")},${token("b")}],
                    "bottomEndpoint":{"searchEndpoint":{"query":"q","params":"videos"}}}}]
            }}}}]}}}""",
        )
        val slice = requireNotNull(response.toSearchPage(Innertube.SongItem::from, "songs%3D"))
        assertEquals(listOf("song"), slice.items.map { it.key })
        assertEquals(listOf("a"), slice.tokens)
        val cursor = CatalogueCursor(search = false)
        val panel = nextContinuation("""{"playlistPanelContinuation":{"contents":[${token("a")}],"playlistId":"p"}}""")
        val pending = cursor.decode(requireNotNull(cursor.page(panel).continuation))
        assertThrows(IllegalStateException::class.java) { cursor.page(panel.copy(flow = "other"), pending) }
    }

    @Test
    fun `browse skips invalid leading inline and legacy tokens`() {
        val shelf = innertubeResponseJson.decodeFromString<MusicShelfRenderer>(
            """{"contents":[${token("")},${token("inline")}],
                "continuations":[{},{"nextContinuationData":{"continuation":"legacy"}}]}""",
        )
        assertEquals("inline", shelf.contents.orEmpty().getContinuation())
        assertEquals("legacy", shelf.continuations.orEmpty().getContinuation())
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
