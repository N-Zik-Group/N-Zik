package app.n_zik.innertube.requests.search

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture
import app.n_zik.innertube.utils.from

internal class FilteredSearchPageTest : CatalogueRequestFixture() {
    private val songs = Innertube.SearchFilter.Song.value
    private val videos = Innertube.SearchFilter.Video.value

    @Test
    fun `guest search keeps only songs across pages and sends the matching cursor`() = runTest {
        val first = firstPage()
        assertEquals(listOf("one" to "First song"), first.items?.map { it.key to it.title })
        val body = requests.single().payload()
        assertEquals("fixture", body.getValue("query").jsonPrimitive.content)
        assertEquals(songs, body.getValue("params").jsonPrimitive.content)

        respond = {
            """{"continuationContents":{"sectionListContinuation":{"contents":[
                ${shelf(videos, "other", "Another video", "unrelated")},
                ${shelf(songs, "two", "Second song")}
            ]}}}"""
        }
        val next = requireNotNull(
            Innertube.searchPageContinuation(requireNotNull(first.continuation), Innertube.SongItem::from),
        ).getOrThrow()

        assertEquals(listOf("two" to "Second song"), next.items?.map { it.key to it.title })
        assertNull(next.continuation)
        assertEquals(listOf(null, "more-songs"), requests.map { it.url.queryParameter("continuation") })
        requests.forEach { request ->
            assertTrue(request.url.encodedPath.endsWith("/search"))
            assertNull(request.header("Cookie"))
            assertNull(request.header("Authorization"))
            assertNull(request.header("X-Goog-AuthUser"))
            assertNull(request.header("X-Goog-PageId"))
        }
    }

    @Test
    fun `an unrecognized next page remains a failure that can be retried`() = runTest {
        val cursor = requireNotNull(firstPage().continuation)
        respond = { """{"continuationContents":{"musicShelfContinuation":{"contents":[{}]}}}""" }

        val next = requireNotNull(Innertube.searchPageContinuation(cursor, Innertube.SongItem::from))

        assertTrue(next.exceptionOrNull() is IllegalStateException)
        respond = { """{"continuationContents":{"musicShelfContinuation":{"contents":[]}}}""" }
        val retry = requireNotNull(Innertube.searchPageContinuation(cursor, Innertube.SongItem::from)).getOrThrow()
        assertEquals(emptyList<Innertube.SongItem>(), retry.items)
        assertNull(retry.continuation)
        assertEquals(listOf(null, "more-songs", "more-songs"), requests.map { it.url.queryParameter("continuation") })
    }

    private suspend fun firstPage(): Innertube.ItemsPage<Innertube.SongItem> {
        Innertube.useLoginForBrowse = true
        Innertube.useLoginForSearch = false
        respond = {
            """{"contents":{"sectionListRenderer":{"contents":[
                ${shelf(videos, "video", "A video", "more-videos")},
                ${shelf(songs, "one", "First song", "more-songs")}
            ]}}}"""
        }
        return requireNotNull(Innertube.searchPage("fixture", songs, Innertube.SongItem::from)?.getOrThrow())
    }

    private fun shelf(filter: String, id: String, title: String, token: String? = null): String {
        val cursor = token?.let { ""","continuations":[{"nextContinuationData":{"continuation":"$it"}}]""" }.orEmpty()
        return """{"musicShelfRenderer":{
            "bottomEndpoint":{"searchEndpoint":{"query":"fixture","params":"$filter"}},
            "contents":[{"musicResponsiveListItemRenderer":{"flexColumns":[
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                    {"text":"$title","navigationEndpoint":{"watchEndpoint":{"videoId":"$id"}}}
                ]}}}
            ]}}]$cursor
        }}"""
    }
}
