package app.n_zik.innertube.browse

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.BrowseEndpoint
import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture

internal class ArtistBrowseTabTest : CatalogueRequestFixture() {
    @Test
    fun `catalogue reads rows from a later tab instead of the earlier header`() = runTest {
        withArtistCatalogue(
            login = false,
            responses = listOf(
                tabs("""{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                    {"musicDescriptionShelfRenderer":{}}
                ]}}}},$catalogueTab"""),
            ),
        ) { requests ->
            val page = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()

            assertEquals(listOf("MPREfirst"), page.items.map { it.key })
            assertNotNull(page.continuation)
            assertEquals(listOf(ObservedRequest("UCartist", null, false)), requests)
        }
    }

    @Test
    fun `a cursor cannot send a request after the browse login generation changes`() = runTest {
        withArtistCatalogue(login = false, responses = listOf(tabs(catalogueTab))) { requests ->
            val page = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()
            Innertube.useLoginForBrowse = true

            val next = YtMusic.getArtistItemsContinuation(requireNotNull(page.continuation))

            assertInstanceOf(CancellationException::class.java, next.exceptionOrNull())
            assertEquals(listOf(ObservedRequest("UCartist", null, false)), requests)
        }
    }

    @Test
    fun `tab follow-up and continuation use the same browse login preference as the first request`() = runTest {
        val lazyTab = """{"tabRenderer":{"endpoint":{"browseEndpoint":{"browseId":"UCartist-list"}}}}"""
        val continuation = """{"continuationContents":{"gridContinuation":{"items":[]}}}"""
        for (login in listOf(false, true)) {
            withArtistCatalogue(
                login,
                listOf(tabs("""{"tabRenderer":{}},$lazyTab"""), tabs(catalogueTab), continuation),
            ) { requests ->
                val page = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()
                val last = requireNotNull(YtMusic.getArtistItemsContinuation(requireNotNull(page.continuation)).getOrThrow())

                assertEquals(listOf("MPREfirst"), page.items.map { it.key })
                assertNull(last.continuation)
                assertEquals(
                    listOf(
                        ObservedRequest("UCartist", null, login),
                        ObservedRequest("UCartist-list", null, login),
                        ObservedRequest(null, "next-artists", login),
                    ),
                    requests,
                )
            }
        }
    }

    @Test
    fun `artist grid retains inline sibling after a metadata continuation`() = runTest {
        val grid = catalogueTab.replace("""items":[""", """items":[
            {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"sibling"}}}},""")
        val end = """{"continuationContents":{"gridContinuation":{"items":[]}}}"""
        withArtistCatalogue(false, listOf(tabs(grid), end, end)) { observed ->
            val first = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()
            val next = YtMusic.getArtistItemsContinuation(requireNotNull(first.continuation)).getOrThrow()
            val last = YtMusic.getArtistItemsContinuation(requireNotNull(next?.continuation)).getOrThrow()
            assertNull(last?.continuation)
            assertEquals(listOf(null, "next-artists", "sibling"), observed.map { it.cursor })
        }
    }

    @Test
    fun `artist shelf only combines distinct cursors when both targets match`() = runTest {
        val terminal = """{"continuationContents":{"musicShelfContinuation":{"contents":[]}}}"""
        for (renderer in listOf("musicShelfRenderer", "musicPlaylistShelfRenderer")) {
            for (target in listOf("videos", "recommendations", "")) {
                val firstPage = """{"contents":{"sectionListRenderer":{"targetId":"$target","contents":[
                    {"$renderer":{"targetId":"videos","contents":[],
                        "continuations":[{"nextContinuationData":{"continuation":"inner"}}]}}
                ],"continuations":[{"nextContinuationData":{"continuation":"outer"}}]}}}"""
                withArtistCatalogue(false, listOf(firstPage, terminal, terminal)) { observed ->
                    val first = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()
                    val second = YtMusic.getArtistItemsContinuation(requireNotNull(first.continuation)).getOrThrow()
                    if (target == "videos") {
                        val last = YtMusic.getArtistItemsContinuation(requireNotNull(second?.continuation)).getOrThrow()
                        assertNull(last?.continuation)
                        assertEquals(listOf(null, "inner", "outer"), observed.map { it.cursor })
                    } else {
                        assertNull(second?.continuation)
                        assertEquals(listOf(null, "inner"), observed.map { it.cursor })
                    }
                }
            }
        }
    }

    @Test
    fun `artist nested continuation skips another target and deduplicates equal cursors`() = runTest {
        val firstPage = """{"contents":{"sectionListRenderer":{"contents":[
            {"musicShelfRenderer":{"targetId":"videos","contents":[],
                "continuations":[{"nextContinuationData":{"continuation":"first"}}]}}
        ]}}}"""
        val continuation = """{"continuationContents":{"sectionListContinuation":{"targetId":"videos","contents":[
            {"musicShelfRenderer":{"targetId":"videos","contents":[],
                "continuations":[{"nextContinuationData":{"continuation":"next"}}]}},
            {"musicShelfRenderer":{"targetId":"related","contents":[],
                "continuations":[{"nextContinuationData":{"continuation":"unrelated"}}]}}
        ],"continuations":[{"nextContinuationData":{"continuation":"next"}}]}}}"""
        val end = """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{
            "targetId":"videos","continuationItems":[]}}]}"""
        withArtistCatalogue(false, listOf(firstPage, continuation, end)) { observed ->
            val first = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()
            val next = YtMusic.getArtistItemsContinuation(requireNotNull(first.continuation)).getOrThrow()
            val last = YtMusic.getArtistItemsContinuation(requireNotNull(next?.continuation)).getOrThrow()
            assertNull(last?.continuation)
            assertEquals(listOf(null, "first", "next"), observed.map { it.cursor })
        }
    }

    @Test
    fun `late artist target keeps matching siblings and drops an unscoped outer cursor`() = runTest {
        fun shelf(target: String, token: String) = """{"musicShelfRenderer":{"targetId":"$target","contents":[],
            "continuations":[{"nextContinuationData":{"continuation":"$token"}}]}}"""
        val first = """{"contents":{"sectionListRenderer":{"contents":[${shelf("", "first")}]}}}"""
        val discovery = """{"continuationContents":{"sectionListContinuation":{
            "contents":[${shelf("videos", "mixed")}]}}}"""
        val mixed = """{"continuationContents":{"sectionListContinuation":{"contents":[
            ${shelf("videos", "a")},${shelf("related", "wrong")},${shelf("videos", "b")}],
            "continuations":[{"nextContinuationData":{"continuation":"unscoped"}}]}}}"""
        val end = """{"continuationContents":{"musicShelfContinuation":{"contents":[]}}}"""
        val direct = mixed.replace("continuationContents", "contents").replace("sectionListContinuation", "sectionListRenderer")
        withArtistCatalogue(false, listOf(direct, end, end)) { observed ->
            val start = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()
            val next = YtMusic.getArtistItemsContinuation(requireNotNull(start.continuation)).getOrThrow()
            val last = YtMusic.getArtistItemsContinuation(requireNotNull(next?.continuation)).getOrThrow()
            assertNull(last?.continuation)
            assertEquals(listOf(null, "a", "b"), observed.map { it.cursor })
        }
        withArtistCatalogue(false, listOf(first, discovery, mixed, end, end)) { observed ->
            var cursor = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow().continuation
            repeat(4) {
                cursor = YtMusic.getArtistItemsContinuation(requireNotNull(cursor)).getOrThrow()?.continuation
            }
            assertNull(cursor)
            assertEquals(listOf(null, "first", "mixed", "a", "b"), observed.map { it.cursor })
        }
    }

    @Test
    fun `artist prefers the section target even when a related shelf comes first`() = runTest {
        val first = """{"contents":{"sectionListRenderer":{"targetId":"videos","contents":[
            {"musicShelfRenderer":{"targetId":"related","contents":[],
                "continuations":[{"nextContinuationData":{"continuation":"wrong"}}]}},
            {"musicShelfRenderer":{"targetId":"videos","contents":[],
                "continuations":[{"nextContinuationData":{"continuation":"right"}}]}}
        ]}}}"""
        val end = """{"continuationContents":{"musicShelfContinuation":{"contents":[]}}}"""
        withArtistCatalogue(false, listOf(first, end)) { observed ->
            val start = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()
            val last = YtMusic.getArtistItemsContinuation(requireNotNull(start.continuation)).getOrThrow()
            assertNull(last?.continuation)
            assertEquals(listOf(null, "right"), observed.map { it.cursor })
        }
    }

    @Test
    fun `music precedes an unrelated playlist and matching actions precede distinct commands`() = runTest {
        val first = """{"contents":{"sectionListRenderer":{"contents":[
            {"musicPlaylistShelfRenderer":{"targetId":"playlist","contents":[],
                "continuations":[{"nextContinuationData":{"continuation":"wrong"}}]}},
            {"musicShelfRenderer":{"targetId":"music","contents":[],
                "continuations":[{"nextContinuationData":{"continuation":"music"}}]}}
        ]}}}"""
        fun batch(key: String) = """{"appendContinuationItemsAction":{"targetId":"music","continuationItems":[
            {"musicTwoRowItemRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"MPRE$key"}},
                "title":{"runs":[{"text":"Album"}]}}},
            {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$key"}}}}
        ]}}"""
        val more = """{"onResponseReceivedActions":[${batch("a")},{"appendContinuationItemsAction":{"targetId":"other"}}],
            "onResponseReceivedCommands":[${batch("a")},${batch("b")}]}"""
        val end = """{"continuationContents":{"musicShelfContinuation":{"contents":[]}}}"""
        withArtistCatalogue(false, listOf(first, more, end, end)) { observed ->
            val start = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()
            val next = YtMusic.getArtistItemsContinuation(requireNotNull(start.continuation)).getOrThrow()
            assertEquals(listOf("MPREa", "MPREb"), next?.items?.map { it.key })
            val second = YtMusic.getArtistItemsContinuation(requireNotNull(next?.continuation)).getOrThrow()
            val last = YtMusic.getArtistItemsContinuation(requireNotNull(second?.continuation)).getOrThrow()
            assertNull(last?.continuation)
            assertEquals(listOf(null, "music", "a", "b"), observed.map { it.cursor })
        }
    }

    private suspend fun withArtistCatalogue(
        login: Boolean,
        responses: List<String>,
        verify: suspend (List<ObservedRequest>) -> Unit,
    ) {
        val observed = mutableListOf<ObservedRequest>()
        Innertube.useLoginForBrowse = login
        respond = { request ->
            val response = responses[observed.size]
            observed += ObservedRequest(
                request.payload()["browseId"]?.jsonPrimitive?.contentOrNull,
                request.url.queryParameter("continuation"),
                request.header("Authorization") != null,
            )
            response
        }
        verify(observed)
    }

    private fun tabs(entries: String) = """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[$entries]}}}"""

    private val catalogueTab = """{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
        {"gridRenderer":{"items":[{"musicTwoRowItemRenderer":{
            "navigationEndpoint":{"browseEndpoint":{"browseId":"MPREfirst"}}, "title":{"runs":[{"text":"Album"}]}
        }}],"continuations":[{"nextContinuationData":{"continuation":"next-artists"}}]}}
    ]}}}}"""

    private data class ObservedRequest(val browseId: String?, val cursor: String?, val authenticated: Boolean)
}
