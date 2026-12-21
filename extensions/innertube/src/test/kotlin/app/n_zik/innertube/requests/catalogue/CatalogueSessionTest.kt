package app.n_zik.innertube.requests.catalogue

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.browse.capturePlaylistBrowseRequest
import app.n_zik.innertube.models.endpoints.BrowseEndpoint
import app.n_zik.innertube.requests.clips.items
import app.n_zik.innertube.requests.playback.lyrics
import app.n_zik.innertube.requests.playback.nextPageContinuation
import app.n_zik.innertube.requests.playback.timedLyrics
import app.n_zik.innertube.requests.search.searchPageContinuation

internal class CatalogueSessionTest : CatalogueRequestFixture() {
    @Test
    fun `visitor rotation invalidates search next and playlist cursors even after a round trip`() = runTest {
        val slice = CatalogueSlice<Innertube.SongItem>(emptyList(), listOf("token"))
        val search = requireNotNull(CatalogueCursor(true).page(slice).continuation)
        val next = requireNotNull(CatalogueCursor(false).page(slice).continuation)
        val playlist = Innertube.capturePlaylistBrowseRequest()
        Innertube.visitorData = selected.visitorData
        playlist.checkCurrent()
        Innertube.visitorData = "replacement"
        Innertube.visitorData = selected.visitorData
        assertThrows(CancellationException::class.java) { playlist.checkCurrent() }
        assertNull(Innertube.searchPageContinuation<Innertube.SongItem>(search) { null })
        assertNull(Innertube.nextPageContinuation(next))
        assertTrue(requests.isEmpty())
        val renewed = CatalogueCursor(true)
        assertEquals(listOf("token"), renewed.decode(requireNotNull(renewed.page(slice).continuation)).tokens)
    }

    @Test
    fun `matching artist carousel retains metadata and inline continuations`() = runTest {
        respond = {
            when (it.url.queryParameter("continuation")) {
                null -> """{"contents":{"sectionListRenderer":{"contents":[{"musicCarouselShelfRenderer":{
                    "header":{"musicCarouselShelfBasicHeaderRenderer":{"moreContentButton":{"buttonRenderer":{
                        "navigationEndpoint":{"browseEndpoint":{"browseId":"UCartist","params":"albums"}}
                    }}}},
                    "contents":[{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"inline"}}}}],
                    "continuations":[{"nextContinuationData":{"continuation":"metadata"}}]
                }}],"continuations":[{"nextContinuationData":{"continuation":"outer"}}]}}}"""
                "metadata" -> """{"continuationContents":{"musicCarouselShelfContinuation":{"contents":[
                    {"musicTwoRowItemRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"MPREalbum"}}}}
                ]}}}"""
                else -> """{"continuationContents":{"gridContinuation":{"items":[]}}}"""
            }
        }
        val first = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", "albums")).getOrThrow()
        val second = YtMusic.getArtistItemsContinuation(requireNotNull(first.continuation)).getOrThrow()
        assertEquals("MPREalbum", second?.items?.single()?.key)
        val third = YtMusic.getArtistItemsContinuation(requireNotNull(second?.continuation)).getOrThrow()
        val last = YtMusic.getArtistItemsContinuation(requireNotNull(third?.continuation)).getOrThrow()
        assertNull(last?.continuation)
        assertEquals(listOf(null, "metadata", "inline", "outer"), requests.map { it.url.queryParameter("continuation") })
    }

    @Test
    fun `category append command retains a multi row podcast episode`() = runTest {
        respond = {
            if (it.url.queryParameter("continuation") == null) {
                """{"contents":{"sectionListRenderer":{"contents":[{"gridRenderer":{"items":[],
                    "continuations":[{"nextContinuationData":{"continuation":"next"}}]}}]}}}"""
            } else {
                """{"onResponseReceivedCommands":[{"appendContinuationItemsAction":{"continuationItems":[
                    {"musicMultiRowListItemRenderer":{"title":{"runs":[{"text":"Episode"}]},
                        "onTap":{"watchEndpoint":{"videoId":"episode-id"}}}}
                ]}}]}"""
            }
        }
        val episode = requireNotNull(Innertube.browseCategory("genre")).getOrThrow().items.single().items.single()
        assertEquals("episode-id", episode.key)
        assertEquals("MUSIC_VIDEO_TYPE_PODCAST_EPISODE", (episode as Innertube.SongItem).info?.endpoint?.type)
    }

    @Test
    fun `plain and timed lyrics route next through the selected browse identity`() = runTest {
        respond = { """{"contents":{"singleColumnMusicWatchNextResultsRenderer":{
            "tabbedRenderer":{"watchNextTabbedResultsRenderer":{"tabs":[]}}
        }}}""" }
        for (login in listOf(false, true)) {
            Innertube.useLoginForBrowse = login
            requests.clear()
            requireNotNull(Innertube.lyrics("12345678901")).getOrThrow()
            Innertube.timedLyrics("12345678901")
            assertEquals(2, requests.size)
            requests.forEach { request ->
                assertTrue(request.url.encodedPath.endsWith("/next"))
                assertEquals(login, request.header("Authorization") != null)
                assertEquals(selected.dataSyncId.takeIf { login }, request.header("X-Goog-PageId"))
                val user = request.payload().getValue("context").jsonObject["user"] as? JsonObject
                assertEquals(selected.dataSyncId.takeIf { login }, user?.get("onBehalfOfUser")?.jsonPrimitive?.contentOrNull)
            }
        }
    }
}
