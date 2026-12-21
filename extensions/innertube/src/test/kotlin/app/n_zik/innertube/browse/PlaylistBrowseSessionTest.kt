package app.n_zik.innertube.browse

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture
import app.n_zik.innertube.session.YouTubeSession

internal class PlaylistBrowseSessionTest : CatalogueRequestFixture() {
    @Test
    fun `a guest podcast request cannot resume with the newly enabled account`() = runTest {
        Innertube.useLoginForBrowse = false
        val guest = Innertube.capturePodcastBrowseRequest()
        Innertube.podcastBrowseBody(guest, browseId = "MPSPtest")
        assertNull(requests.single().header("Authorization"))
        Innertube.useLoginForBrowse = true
        val failure = runCatching { Innertube.podcastBrowseBody(guest, continuation = "expired") }.exceptionOrNull()
        assertInstanceOf(CancellationException::class.java, failure)
        assertEquals(1, requests.size)
        val current = Innertube.capturePodcastBrowseRequest()
        Innertube.podcastBrowseBody(current, browseId = "MPSPtest")
        assertEquals(selected.dataSyncId, requests.last().header("X-Goog-PageId"))
    }

    @Test
    fun `logged out podcast response is rejected for an account but allowed for a guest`() = runTest {
        val body = """{"responseContext":{"mainAppWebResponseContext":{"loggedOut":true}}}"""
        respond = { body }
        Innertube.useLoginForBrowse = true
        val account = Innertube.capturePodcastBrowseRequest()
        val failure = runCatching { Innertube.podcastBrowseBody(account, continuation = "next") }.exceptionOrNull()
        assertInstanceOf(IllegalStateException::class.java, failure)
        Innertube.useLoginForBrowse = false
        assertEquals(body, Innertube.podcastBrowseBody(Innertube.capturePodcastBrowseRequest(), browseId = "MPSPtest"))
    }

    @Test
    fun `explicit playlist read cannot cross logout or reuse a previous generation after login`() = runTest {
        Innertube.useLoginForBrowse = false
        val account = Innertube.capturePlaylistBrowseRequest(forceAccount = true)
        Innertube.browsePlaylist(account, browseId = "VLPLtest")
        assertEquals(selected.dataSyncId, requests.single().header("X-Goog-PageId"))
        for (replacement in listOf(YouTubeSession(null, "visitor", null, null), selected)) {
            Innertube.replaceYouTubeSession(replacement)
            val failure = runCatching { Innertube.browsePlaylist(account, continuation = "expired") }.exceptionOrNull()
            assertInstanceOf(CancellationException::class.java, failure)
        }
        assertEquals(1, requests.size)
    }
}
