package app.n_zik.innertube.browse

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale as InnerTubeLocale
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifyOrder
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.innertube.CatalogueRequestFixture
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.PlaylistBrowseRequest
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.browsePlaylist
import app.n_zik.innertube.capturePlaylistBrowseRequest
import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.requests.albumVideoItems

internal class InnertubeBrowseExecutionTest : CatalogueRequestFixture() {
    @Test
    fun `album header prevents a shorter uncounted playlist replacing the album`() = runTest {
        var subtitle = "3 titres • 10 min"
        respond = { request ->
            if (request.payload()["browseId"]?.jsonPrimitive?.content == "MPREalbum") {
                """{"microformat":{"microformatDataRenderer":{"urlCanonical":"https://music.youtube.com/playlist?list=PLalbum"}},
                    "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{
                        "contents":[{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Album"}]},"subtitle":{},
                            "secondSubtitle":{"runs":[{"text":"$subtitle"}]}}}]
                    }}}}]}}}"""
            } else {
                """{"contents":{"sectionListRenderer":{"contents":[{"musicPlaylistShelfRenderer":{
                    "playlistId":"PLalbum","contents":[{"musicResponsiveListItemRenderer":{
                        "flexColumns":[],"playlistItemData":{"videoId":"first"}
                    }}]
                }}]}}}"""
            }
        }
        val partial = YtMusic.getAlbum("MPREalbum").getOrThrow()
        assertEquals(3, partial.album.songCount)
        assertEquals(1, partial.songs.size)
        assertEquals(false, partial.songsComplete)
        for (metadata in listOf("2025 • 10 min", "12 min • 2025", "2025 • 45 minutes • 12 sec")) {
            subtitle = metadata
            val page = YtMusic.getAlbum("MPREalbum").getOrThrow()
            assertEquals(null, page.album.songCount)
            assertTrue(page.songsComplete)
        }
    }

    @Test
    fun `album videos stay anonymous while localized recommendations follow browse mode`() = runTest {
        val original = Innertube.locale
        for (enabled in listOf(false, true)) {
            Innertube.useLoginForBrowse = enabled
            requests.clear()
            Innertube.albumVideoItems("album")
            Innertube.browse(browseId = "related", hl = "en")
            assertEquals(listOf("album", "related"), requests.map { it.payload()["browseId"]?.jsonPrimitive?.content })
            val (clips, recommendations) = requests
            assertNull(clips.header("Cookie"))
            assertNull(clips.header("Authorization"))
            assertTrue(clips.header("X-Goog-AuthUser") != selected.authUser)
            assertNull(clips.header("X-Goog-PageId"))
            assertEquals(enabled, recommendations.header("Authorization") != null)
            val client = recommendations.payload().getValue("context").jsonObject.getValue("client").jsonObject
            assertEquals(original.gl, client["gl"]?.jsonPrimitive?.content)
            assertEquals("en", client["hl"]?.jsonPrimitive?.content)
            assertEquals(original, Innertube.locale)
        }
    }

    @Test
    fun `playlist first page and continuation use the captured guest visitor and locale`() = runTest {
        Innertube.useLoginForBrowse = false
        val request = PlaylistBrowseRequest(
            Innertube.browseSessionGeneration.value, forceAccount = false,
            visitorData = "visitor-first", guest = true, locale = InnerTubeLocale(gl = "CA", hl = "fr"),
        )
        Innertube.browsePlaylist(request, browseId = "VLPLtest")
        Innertube.browsePlaylist(request, continuation = "next-token")
        assertEquals(2, requests.size)
        requests.forEach {
            val client = it.payload().getValue("context").jsonObject.getValue("client").jsonObject
            assertEquals("visitor-first", client["visitorData"]?.jsonPrimitive?.content)
            assertEquals("CA", client["gl"]?.jsonPrimitive?.content)
            assertEquals("fr", client["hl"]?.jsonPrimitive?.content)
            assertEquals(null, it.header("Authorization"))
        }
        assertEquals("next-token", requests.last().url.queryParameter("continuation"))
    }

    @Test
    fun `explicit private browse remains independent and cannot publish a logged out snapshot`() = runTest {
        Innertube.useLoginForBrowse = false
        val request = Innertube.capturePlaylistBrowseRequest(forceAccount = true)
        respond = { """{"responseContext":{"mainAppWebResponseContext":{"loggedOut":true}}}""" }
        assertTrue(runCatching { Innertube.browsePlaylist(request, browseId = "VLPLtest") }.isFailure)
        assertEquals(selected.dataSyncId, requests.single().header("X-Goog-PageId"))
    }

    @Test
    fun `guest mix clears visitor data on the supplied transport and closes on failure`() = runTest {
        val supplied = mockk<InnerTube>()
        val guest = mockk<InnerTube>(relaxUnitFun = true)
        val failure = IllegalStateException("request failed")
        every { supplied.createIsolatedSession(includeAccount = false) } returns guest
        coEvery {
            guest.browse(YouTubeClient.WEB_REMIX, browseId = null, continuation = "guest-token")
        } throws failure

        val result = runCatching {
            Innertube.browseGuestMix(YouTubeLocale("FR", "fr"), continuation = "guest-token", transport = supplied)
        }

        assertSame(failure, result.exceptionOrNull())
        verifyOrder {
            guest.locale = InnerTubeLocale(gl = "FR", hl = "fr")
            guest.visitorData = null
            guest.close()
        }
    }
}
