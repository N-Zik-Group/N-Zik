package app.n_zik.innertube.requests.catalogue

import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.models.renderers.getContinuation
import app.n_zik.innertube.models.responses.NextResponse
import app.n_zik.innertube.models.responses.SearchResponse
import app.n_zik.innertube.requests.playback.continuationSongsPage
import app.n_zik.innertube.requests.playback.initialQueue
import app.n_zik.innertube.requests.playback.radioFilters
import app.n_zik.innertube.requests.search.SearchContinuationResponse
import app.n_zik.innertube.requests.search.toSearchPage
import app.n_zik.innertube.transport.innertubeResponseJson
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

    @Test
    fun `unknown search renderers fail but explicit empty results stay terminal`() {
        fun parse(contents: String) = innertubeResponseJson.decodeFromString<SearchResponse>(
            """{"contents":$contents}""",
        ).toSearchPage(Innertube.SongItem::from)

        assertThrows(IllegalStateException::class.java) { parse("""{"futureSearchRenderer":{}}""") }
        val nested = """{"itemSectionRenderer":{"contents":[{"messageRenderer":{"text":{"simpleText":"Empty"}}}]}}"""
        for (tabbed in listOf(false, true)) {
            fun results(rows: String): String {
                val section = """{"sectionListRenderer":{"contents":[$rows]}}"""
                return if (!tabbed) section else
                    """{"tabbedSearchResultsRenderer":{"tabs":[{"tabRenderer":{"content":$section}}]}}"""
            }
            for (rows in listOf("", nested, """{"musicShelfRenderer":{"contents":[]}}""")) {
                val page = parse(results(rows))
                assertEquals(emptyList<Innertube.SongItem>(), page.items)
                assertEquals(emptyList<String>(), page.tokens)
            }
            assertThrows(IllegalStateException::class.java) { parse(results("""{"futureRenderer":{}}""")) }
        }
        val terminal = searchContinuation("""{"continuationContents":{"sectionListContinuation":{"contents":[$nested]}}}""")
        assertEquals(emptyList<String>(), terminal.tokens)
    }

    @Test
    fun `unknown search sections fail even with a usable cursor`() {
        val section = """{"contents":[{"futureRenderer":{}}],
            "continuations":[{"nextContinuationData":{"continuation":"unexpected"}}]}"""
        assertThrows(IllegalStateException::class.java) {
            innertubeResponseJson.decodeFromString<SearchResponse>(
                """{"contents":{"sectionListRenderer":$section}}""",
            ).toSearchPage(Innertube.SongItem::from)
        }
        assertThrows(IllegalStateException::class.java) {
            searchContinuation("""{"continuationContents":{"sectionListContinuation":$section}}""")
        }
    }

    @Test
    fun `search filters section cursors and checks each append against its own shelf`() {
        fun shelf(id: String, category: String) = """{"musicShelfRenderer":{"targetId":"$id",
            "contents":[${token(id)}],"bottomEndpoint":{"searchEndpoint":{"query":"q","params":"$category"}}}}"""
        fun page(rows: String, outer: String) = innertubeResponseJson.decodeFromString<SearchResponse>(
            """{"contents":{"sectionListRenderer":{"contents":[$rows],"targetId":"$outer",
                "continuations":[{"nextContinuationData":{"continuation":"section"}}]}}}""",
        ).toSearchPage(Innertube.SongItem::from, "songs")
        val unrelated = shelf("other", "videos")
        assertEquals(emptyList<String>(), page(unrelated, "other").tokens)
        val rows = """${shelf("a", "songs")},$unrelated,${shelf("b", "songs")}"""
        assertEquals(listOf("a", "b"), page(rows, "").tokens)
        val slice = page(rows, "a")
        assertEquals(listOf("a", "b", "section"), slice.tokens)
        val cursor = CatalogueCursor(search = true)
        val first = cursor.decode(requireNotNull(cursor.page(slice).continuation))
        fun append(id: String, pending: CataloguePosition) =
            innertubeResponseJson.decodeFromString<SearchContinuationResponse>(
                """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{
                    "targetId":"$id","continuationItems":[${searchSong(id)}]}}]}""",
            ).toSearchPage(Innertube.SongItem::from, pending.flow, pending.targets[pending.tokens.first()])
        assertThrows(IllegalStateException::class.java) { append("other", first) }
        val next = cursor.decode(requireNotNull(cursor.page(append("a", first), first).continuation))
        assertEquals(listOf("b"), append("b", next).items.map { it.key })
        assertThrows(IllegalStateException::class.java) { append("a", next) }
    }

    @Test
    fun `targeted search rejects unrelated sections but accepts explicit matches and empty pages`() {
        fun more(rows: String) = innertubeResponseJson.decodeFromString<SearchContinuationResponse>(
            """{"continuationContents":{"sectionListContinuation":{"targetId":"other","contents":[$rows]}}}""",
        ).toSearchPage(Innertube.SongItem::from, target = "songs")
        val unlabelled = """{"musicShelfRenderer":{"contents":[${searchSong("wrong")}]}}"""
        val unrelated = """{"musicShelfRenderer":{"targetId":"other","contents":[${searchSong("wrong")}]}}"""
        val matching = """{"musicShelfRenderer":{"targetId":"songs","contents":[${searchSong("right")}]}}"""
        assertThrows(IllegalStateException::class.java) { more(unlabelled) }
        assertThrows(IllegalStateException::class.java) { more(unrelated) }
        assertEquals(listOf("right"), more("$unlabelled,$matching").items.map { it.key })
        assertEquals(emptyList<String>(), more("").tokens)
    }

    @Test
    fun `encoded search category preserves repeated songs and ordered unique cursors for the matching target`() {
        val slice = innertubeResponseJson.decodeFromString<SearchContinuationResponse>(
            """{"continuationContents":{"sectionListContinuation":{"targetId":"songs","contents":[
                {"musicShelfRenderer":{"targetId":"other","contents":[{}]}},
                {"musicShelfRenderer":{"targetId":"songs","contents":[${searchSong("same")},${token("first")},${searchSong("same")}],
                    "bottomEndpoint":{"searchEndpoint":{"query":"q","params":"songs%3d"}},
                    "continuations":[{"nextContinuationData":{"continuation":"second"}}]}},
                {"musicShelfRenderer":{"targetId":"songs","contents":[{}],
                    "bottomEndpoint":{"searchEndpoint":{"query":"q","params":"videos"}}}}
            ],"continuations":[{"nextContinuationData":{"continuation":"first"}},
                               {"nextContinuationData":{"continuation":"last"}}]}}}""",
        ).toSearchPage(Innertube.SongItem::from, "songs=", target = "songs")
        assertEquals(listOf("same", "same"), slice.items.map { it.key })
        assertEquals(listOf("first", "second", "last"), slice.tokens)
        assertEquals(mapOf("first" to "songs", "second" to "songs", "last" to "songs"), slice.targets)
    }

    @Test
    fun `sole section cursor inherits the only search shelf target`() {
        val slice = innertubeResponseJson.decodeFromString<SearchResponse>(
            """{"contents":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{
                "targetId":"songs","contents":[${searchSong("song")}]}}],
                "continuations":[{"nextContinuationData":{"continuation":"more"}}]}}}""",
        ).toSearchPage(Innertube.SongItem::from)
        assertEquals(listOf("more"), slice.tokens)
        assertEquals(mapOf("more" to "songs"), slice.targets)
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
