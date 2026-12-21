package app.n_zik.innertube.session

import app.n_zik.innertube.browse.browseYouTubeHomePage
import app.n_zik.innertube.browse.captureYouTubeHomeBrowseScope
import app.n_zik.innertube.commands.YouTubePublicationCommands

import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.requests.discovery.discoverPage
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.browse.browsePlaylist
import app.n_zik.innertube.browse.capturePlaylistBrowseRequest
import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture
import app.n_zik.innertube.transport.publishPlayback

internal class InnertubeAccountPolicyTest : CatalogueRequestFixture() {
    @Test
    fun `only a second signed out response for the current authenticated account signals expiration`() = runTest {
        val rejected = """{"responseContext":{"mainAppWebResponseContext":{"loggedOut":true}}}"""
        val expired = mutableListOf<YouTubeSession>()
        val previous = Innertube.onYouTubeSessionExpired
        try {
            Innertube.onYouTubeSessionExpired = { expired += it }
            respond = { rejected }
            Innertube.useLoginForBrowse = false
            browseYouTubeHomePage(captureYouTubeHomeBrowseScope(Innertube, true), null)
            assertEquals(1, requests.size)
            assertTrue(expired.isEmpty())

            Innertube.useLoginForBrowse = true
            suspend fun rejectedHome() {
                requests.clear()
                val scope = captureYouTubeHomeBrowseScope(Innertube, true)
                assertTrue(runCatching { browseYouTubeHomePage(scope, "next") }.isFailure)
                assertEquals(2, requests.size)
                requests.forEach { assertEquals(selected.dataSyncId, it.header("X-Goog-PageId")) }
            }
            respond = { if (requests.size == 1) rejected else "{}" }
            rejectedHome()
            respond = {
                if (requests.size == 2) {
                    Innertube.replaceYouTubeSession(selected.copy(delegated = false))
                    Innertube.replaceYouTubeSession(selected)
                }
                rejected
            }
            rejectedHome()
            assertTrue(expired.isEmpty())
            respond = { rejected }
            rejectedHome()
            assertEquals(listOf(selected), expired)
        } finally {
            Innertube.onYouTubeSessionExpired = previous
        }
    }

    @Test
    fun `disabled publication makes no request and isolated account reads retain delegation`() = runTest {
        Innertube.useLoginForBrowse = true
        Innertube.publishPlayback("12345678901", "unused", false, Innertube.browseSessionGeneration.value) { false }
        assertTrue(requests.isEmpty())
        Innertube.useLoginForBrowse = false
        YouTubePublicationCommands.withIsolatedSession(selected) { source ->
            source.accountMenu(YouTubeClient.WEB_REMIX)
        }
        assertEquals(selected.dataSyncId, requests.single().header("X-Goog-PageId"))
        assertEquals(selected.authUser, requests.single().header("X-Goog-AuthUser"))
        assertTrue(runCatching {
            YouTubePublicationCommands.withIsolatedSession(selected.copy(delegated = false)) { error("wrong account") }
        }.exceptionOrNull()?.message == "Publication account changed")
    }

    @Test
    fun `pausing a signed in search discards the in flight response and strips delegated identity`() = runTest {
        Innertube.useLoginForBrowse = true
        Innertube.useLoginForSearch = true
        respond = {
            Innertube.useLoginForSearch = false
            "{}"
        }
        val result = runCatching { Innertube.search(query = "pending") }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
        assertEquals(selected.dataSyncId, requests.single().header("X-Goog-PageId"))
        requests.clear()
        Innertube.search(query = "guest")
        Innertube.search(continuation = "next")
        Innertube.getSearchSuggestions("guest")
        assertEquals(3, requests.size)
        requests.forEach {
            assertEquals(null, it.header("Authorization"))
            assertFalse(it.header("Cookie")?.contains("SAPISID=mock-cookie") == true)
            assertEquals(null, it.header("X-Goog-PageId"))
        }
        assertTrue(Innertube.useLoginForBrowse)
    }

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
                Innertube.discoverPage(forceRefresh = true).getOrThrow()
                Innertube.search(query = "query")
                Innertube.search(continuation = "search-cursor")
                Innertube.getSearchSuggestions("query")

                assertEquals(11, requests.size)
                requests.forEachIndexed { index, request ->
                    val login = session.cookie != null && (if (index < 8) browse else index < 10 && search)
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
