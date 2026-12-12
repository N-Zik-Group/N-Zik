package app.n_zik.innertube

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class InnertubeAccountPolicyTest : CatalogueRequestFixture() {
    @Test
    fun `wire identity follows the owning preference on first and subsequent requests`() = runTest {
        val guest = YouTubeSession(null, "visitor", null, null)
        for (session in listOf(guest, selected.copy(delegated = false), selected)) {
            Innertube.replaceYouTubeSession(session)
            for (browse in listOf(false, true)) for (search in listOf(false, true)) {
                Innertube.useLoginForBrowse = browse
                Innertube.useLoginForSearch = search
                requests.clear()
                Innertube.browse(browseId = "browse-id")
                Innertube.browse(continuation = "browse-cursor")
                Innertube.getQueue(videoIds = listOf("12345678901"))
                Innertube.next("12345678901")
                Innertube.next(null, continuation = "next-cursor")
                val playlist = Innertube.capturePlaylistBrowseRequest()
                Innertube.browsePlaylist(playlist, browseId = "VLPLtest")
                Innertube.browsePlaylist(playlist, continuation = "playlist-cursor")
                Innertube.search(query = "query")
                Innertube.search(continuation = "search-cursor")
                Innertube.getSearchSuggestions("query")

                assertEquals(10, requests.size)
                requests.forEachIndexed { index, request ->
                    val login = session.cookie != null && (if (index < 7) browse else search)
                    val page = session.dataSyncId.takeIf { login && session.delegated }
                    assertEquals(login, request.header("Authorization") != null)
                    assertEquals(login, request.header("Cookie")?.contains("SAPISID=mock-cookie") == true)
                    assertEquals(page, request.header("X-Goog-PageId"))
                    if (login) assertEquals(session.authUser, request.header("X-Goog-AuthUser"))
                    else assertFalse(request.header("X-Goog-AuthUser") == selected.authUser)
                    val context = request.payload().getValue("context").jsonObject
                    val user = context["user"] as? JsonObject
                    val behalf = user?.get("onBehalfOfUser")?.jsonPrimitive?.contentOrNull
                    if (!login) assertEquals(null, behalf)
                    if (login && session.delegated) assertEquals(page, behalf)
                    assertEquals("visitor", context.getValue("client").jsonObject["visitorData"]?.jsonPrimitive?.content)
                }
            }
        }
    }

    @Test
    fun `ordinary account changes during reads invalidate the result and the previous cursor`() = runTest {
        val single = selected.copy(delegated = false)
        Innertube.replaceYouTubeSession(single)
        Innertube.useLoginForBrowse = true
        val playlist = Innertube.capturePlaylistBrowseRequest()
        respond = {
            Innertube.replaceYouTubeSession(selected)
            Innertube.replaceYouTubeSession(single)
            "{}"
        }
        assertTrue(runCatching { Innertube.getQueue(playlistId = "PLtest") }.isFailure)
        assertTrue(runCatching { Innertube.browsePlaylist(playlist, continuation = "expired") }.isFailure)
        assertEquals(1, requests.size)
        respond = {
            Innertube.replaceYouTubeSession(YouTubeSession(null, null, null, null))
            "{}"
        }
        assertTrue(runCatching { Innertube.browse(browseId = "home") }.isFailure)
        assertEquals(2, requests.size)
    }
}
