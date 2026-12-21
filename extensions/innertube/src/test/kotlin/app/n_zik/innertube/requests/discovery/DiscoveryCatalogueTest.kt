package app.n_zik.innertube.requests.discovery

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innertubeResponseJson
import app.n_zik.innertube.models.responses.GetSearchSuggestionsResponse
import app.n_zik.innertube.requests.catalogue.browseCategory
import app.n_zik.innertube.requests.catalogue.podcastHeader
import app.n_zik.innertube.requests.clips.items
import app.n_zik.innertube.requests.search.parseTypedSuggestions
import app.n_zik.innertube.requests.search.searchSuggestionsWithItems

internal class DiscoveryCatalogueTest : CatalogueRequestFixture() {
    @Test
    fun `typed suggestions keep queries and cards in a nested music shelf`() = runTest {
        respond = { """{"contents":[{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[
            {"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"the weeknd"},{"text":" starboy"}]},"navigationEndpoint":{}}},
            {"musicResponsiveListItemRenderer":{"flexColumns":[],"playlistItemData":{"videoId":"track"}}}
        ]}}]}}]}""" }
        val page = checkNotNull(Innertube.searchSuggestionsWithItems("the weeknd")).getOrThrow()
        assertEquals(listOf("the weeknd starboy"), page.queries)
        assertEquals("track", page.recommendedSong?.key)
    }

    private val first = """{"contents":{"sectionListRenderer":{"contents":[{"gridRenderer":{"items":[],
        "continuations":[{"nextContinuationData":{"continuation":"next"}}]}}]}}}"""
    private val album = """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Release"}]},
        "navigationEndpoint":{"browseEndpoint":{"browseId":"MPREalbum"}}}}"""

    @Test
    fun `dedicated releases retry after empty response and include later grids`() = runTest {
        respond = { """{"contents":{"sectionListRenderer":{"contents":[]}}}""" }
        assertTrue(Innertube.discoverPageNewAlbums().isFailure)
        respond = {
            if (it.url.queryParameter("continuation") == null) first
            else """{"continuationContents":{"gridContinuation":{"items":[$album]}}}"""
        }
        assertEquals("MPREalbum", Innertube.discoverPageNewAlbums().getOrThrow().newReleaseAlbums.single().key)
        assertEquals("FEmusic_new_releases_albums", requests.first().payload()["browseId"]?.jsonPrimitive?.content)
        assertEquals(3, requests.size)
    }

    @Test
    fun `mood grids load beyond preview and untitled categories retain playable rows`() = runTest {
        respond = {
            if (it.url.queryParameter("continuation") == null) first
            else """{"continuationContents":{"gridContinuation":{"items":[{"musicNavigationButtonRenderer":{
                "buttonText":{"runs":[{"text":"Jazz"}]},"solid":{"leftStripeColor":123},
                "clickCommand":{"browseEndpoint":{"browseId":"genre","params":"jazz"}}
            }}]}}}"""
        }
        assertEquals("Jazz", Innertube.moodCatalogue().getOrThrow().moods.single().title)
        respond = { """{"contents":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[
            {"musicResponsiveListItemRenderer":{"flexColumns":[],"playlistItemData":{"videoId":"track"}}}
        ]}}]}}}""" }
        val section = requireNotNull(Innertube.browseCategory("genre")).getOrThrow().items.single()
        assertEquals("", section.title)
        assertEquals("track", section.items.single().key)
    }

    @Test
    fun `mood append actions preserve navigation buttons and empty categories remain retryable`() = runTest {
        respond = {
            if (it.url.queryParameter("continuation") == null) first
            else """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
                {"musicNavigationButtonRenderer":{"buttonText":{"runs":[{"text":"Focus"}]},"solid":{"leftStripeColor":12},
                    "clickCommand":{"browseEndpoint":{"browseId":"genre","params":"focus"}}}}
            ]}}]}"""
        }
        assertEquals("focus", Innertube.moodCatalogue().getOrThrow().moods.single().endpoint.params)
        respond = { """{"contents":{"sectionListRenderer":{"contents":[]}}}""" }
        assertTrue(requireNotNull(Innertube.browseCategory("genre")).isFailure)
    }

    @Test
    fun `typed suggestions tolerate unknown peers but reject unknown only responses`() = runTest {
        respond = { """{"contents":[{"futureRenderer":{}},{"sectionListRenderer":{"contents":[
            {"otherRenderer":{}},{"musicShelfRenderer":{"contents":[
                {"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"jazz"}]},"navigationEndpoint":{}}}
            ]}}
        ]}}]}""" }
        assertEquals(listOf("jazz"), checkNotNull(Innertube.searchSuggestionsWithItems("ja")).getOrThrow().queries)
        respond = { """{"contents":[{"futureRenderer":{}}]}""" }
        assertTrue(checkNotNull(Innertube.searchSuggestionsWithItems("ja")).isFailure)
    }

    @Test
    fun `mixed suggestions keep queries and media from one section`() {
        val response = innertubeResponseJson.decodeFromString<GetSearchSuggestionsResponse>(
            """{"contents":[{"searchSuggestionsSectionRenderer":{"contents":[
                {"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"jazz"}]},"navigationEndpoint":{}}},
                {"musicResponsiveListItemRenderer":{"flexColumns":[],"playlistItemData":{"videoId":"track"}}}
            ]}}]}""",
        )
        val page = parseTypedSuggestions(response)
        assertEquals(listOf("jazz"), page.queries)
        assertEquals("track", page.recommendedSong?.key)
    }

    @Test
    fun `podcast owner does not load the next episode batch`() = runTest {
        respond = { """{"contents":{"twoColumnBrowseResultsRenderer":{
            "tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[{"musicResponsiveHeaderRenderer":{
                "straplineTextOne":{"runs":[{"text":"Owner","navigationEndpoint":{"browseEndpoint":{"browseId":"UCowner"}}}]}
            }}]}}}}],
            "secondaryContents":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{
                "continuations":[{"nextContinuationData":{"continuation":"loop"}}]
            }}]}}
        }}}""" }
        val page = requireNotNull(Innertube.podcastHeader("MPSPshow")).getOrThrow()
        assertEquals("UCowner", page.authorBrowseId)
        assertEquals(1, requests.size)
    }
}
