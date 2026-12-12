package app.n_zik.innertube

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

import app.n_zik.innertube.models.BrowseEndpoint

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
