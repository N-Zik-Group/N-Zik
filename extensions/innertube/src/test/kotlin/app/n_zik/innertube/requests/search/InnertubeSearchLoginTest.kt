package app.n_zik.innertube.requests.search

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.requests.catalogue.albumPage
import app.n_zik.innertube.requests.playback.albumVideoItems
import app.n_zik.innertube.requests.playback.musicVideoDestination
import app.n_zik.innertube.requests.playback.song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture
import app.n_zik.innertube.transport.searchSetLogin

internal class InnertubeSearchLoginTest : CatalogueRequestFixture() {
    @Test
    fun `typing and technical search stay anonymous while empty history and search use login`() = runTest {
        Innertube.useLoginForSearch = true
        Innertube.useLoginForBrowse = true
        Innertube.musicVideoDestination("abcdefghijk")
        Innertube.song("abcdefghijk", guest = true)
        Innertube.albumVideoItems("album")
        Innertube.albumPage("album", guest = true)
        Innertube.getSearchSuggestions("typing")
        Innertube.guestSearchItems<Innertube.ArtistItem>("artist", Innertube.SearchFilter.Artist.value) { null }
        Innertube.guestSearchItems<Innertube.SongItem>("song", Innertube.SearchFilter.Song.value) { null }
        Innertube.getSearchSuggestions("")
        Innertube.search(query = "submitted")
        assertEquals(9, requests.size)
        requests.take(7).forEach {
            assertNull(it.header("Cookie"))
            assertNull(it.header("Authorization"))
            assertTrue(it.header("X-Goog-AuthUser") != selected.authUser)
            assertNull(it.header("X-Goog-PageId"))
        }
        requests.drop(7).forEach { assertTrue(it.header("Authorization") != null) }
    }

    @Test
    fun `search delegates enabled login and forces guest mode when disabled`() {
        assertNull(searchSetLogin(true))
        assertEquals(false, searchSetLogin(false))
    }

    @Test
    fun `ordinary search rejects a stale first page continuation or suggestion even if consent returns`() = runTest {
        Innertube.replaceYouTubeSession(selected.copy(delegated = false))
        Innertube.useLoginForSearch = true
        respond = {
            Innertube.useLoginForSearch = false
            Innertube.useLoginForSearch = true
            "{}"
        }
        assertTrue(runCatching { Innertube.search(query = "query") }.isFailure)
        assertTrue(runCatching { Innertube.search(continuation = "cursor") }.isFailure)
        assertTrue(runCatching { Innertube.getSearchSuggestions("query") }.isFailure)
        assertEquals(3, requests.size)
    }
}
