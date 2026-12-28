package app.n_zik.android.data.sync

import java.io.IOException
import io.ktor.http.HttpStatusCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.n_zik.android.feature.library.playlists.menu.online.destinationPlaylistId
import app.n_zik.android.feature.library.playlists.menu.online.playlistMoveIndex
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.playlist.PlaylistPage
import app.n_zik.innertube.transport.InnertubeHttpException

class YouTubePlaylistPublicationTest {
    @Test
    fun `move destinations reject invalid input and skip only the same contiguous range`() {
        val selected = setOf(3, 1, 2)
        assertNull(playlistMoveIndex("2", 4, selected))
        assertEquals(1, playlistMoveIndex("2", 4, setOf(1, 3, 5)))
        assertEquals(0, playlistMoveIndex("1", 4, selected))
        assertEquals(3, playlistMoveIndex("4", 4, selected))
        assertNull(playlistMoveIndex("0", 4, selected))
        assertNull(playlistMoveIndex("5", 4, selected))
        assertNull(playlistMoveIndex("1.5", 4, selected))
        assertNull(playlistMoveIndex("1", 4, emptySet()))
    }

    @Test
    fun `copy requires a distinct ordinary playlist even when ids use different browse prefixes`() {
        assertNull(destinationPlaylistId("PLsource", "VLPLsource"))
        assertNull(destinationPlaylistId("VLPLsource", "PLsource"))
        assertNull(destinationPlaylistId("RDmix", "PLsource"))
        assertNull(destinationPlaylistId("PLone&list=PLother", "PLsource"))
        assertEquals("PLother", destinationPlaylistId(" VLPLother ", "PLsource"))
    }

    @Test
    fun `retry keeps the remote prefix in order and only sends its missing suffix`() {
        val desired = listOf("first", "second", "third")
        val occurrences = requireNotNull(recoverYouTubePlaylistOccurrences(
            desired, listOf("first" to "one", "second" to "two"), confirmedCount = 1,
        ))

        assertEquals(listOf("first", "second"), occurrences.keys.toList())
        assertEquals("two", occurrences["second"])
        assertEquals(listOf("third"), desired.drop(occurrences.size))
    }

    @Test
    fun `retry rejects remote edits and reads that omit confirmed tracks`() {
        val desired = listOf("first", "second")
        assertNull(recoverYouTubePlaylistOccurrences(desired, listOf("second" to "two"), confirmedCount = 0))
        assertNull(recoverYouTubePlaylistOccurrences(desired, emptyList(), confirmedCount = 1))
        assertNull(recoverYouTubePlaylistOccurrences(
            desired, listOf("first" to "one", "second" to "two", "extra" to "three"), confirmedCount = 2,
        ))
        assertNull(recoverYouTubePlaylistOccurrences(
            listOf("first", "first"), listOf("first" to "one", "first" to "two"), confirmedCount = 2,
        ))
    }

    @Test
    fun `resume requires a verified editable destination and an explicitly empty initial playlist`() {
        val item = Innertube.PlaylistItem(
            info = Innertube.Info("Source", NavigationEndpoint.Endpoint.Browse(browseId = "VLremote")),
            channel = Innertube.Info("Owner", NavigationEndpoint.Endpoint.Browse(browseId = "owner")),
            songCount = 0,
            isEditable = true,
            thumbnail = null,
        )
        val page = PlaylistPage(item, null, emptyList(), null, null, isEditable = true, explicitlyEmpty = true)
        assertTrue(canResumeYouTubePlaylist(page, "Source", "owner"))
        assertTrue(canResumeYouTubePlaylist(page, null, "owner"))
        assertFalse(canResumeYouTubePlaylist(page, "Renamed local source", "owner"))
        assertFalse(canResumeYouTubePlaylist(page, "Source", null))
        assertFalse(canResumeYouTubePlaylist(page, "Source", "another-owner"))
        assertFalse(canResumeYouTubePlaylist(page.copy(playlist = item.copy(channel = null)), "Source", "owner"))
        assertFalse(canResumeYouTubePlaylist(page.copy(explicitlyEmpty = false), "Source", "owner"))
    }

    @Test
    fun `displaced publication remains discoverable without binding to a reused local ID`() {
        val previous = pendingYouTubePlaylistMarker("generation", "account", 7)
        val current = pendingYouTubePlaylistMarker("generation~revision", "account", 7)
        assertNotEquals(previous, current)
        val value = PendingYouTubePlaylist("PLremote", 2).encode()
        assertEquals("PLremote", pendingYouTubePlaylistRemoteId(previous, value, "generation", "account"))
        assertEquals("PLremote", pendingYouTubePlaylistRemoteId(current, value, "generation", "account"))
        assertNull(pendingYouTubePlaylistRemoteId(previous, value, "generation", "other"))
        assertNull(pendingYouTubePlaylistRemoteId(current, value, "other", "account"))
    }

    @Test
    fun `a definite rejection allows retry but no response preserves the pending creation`() {
        assertTrue(isDefinitivePlaylistCreationRejection(InnertubeHttpException("createPlaylist", HttpStatusCode.Forbidden)))
        assertFalse(isDefinitivePlaylistCreationRejection(InnertubeHttpException("createPlaylist", HttpStatusCode.ServiceUnavailable)))
        assertFalse(isDefinitivePlaylistCreationRejection(IOException("No response")))
    }

    @Test
    fun `durable progress distinguishes profiles and accounts and requires a confirmed remote ID`() {
        val marker = pendingYouTubePlaylistMarker("work-a", "account-a", 5)
        assertNotEquals(marker, pendingYouTubePlaylistMarker("work-a", "account-b", 5))
        assertNotEquals(marker, pendingYouTubePlaylistMarker("work-b", "account-a", 5))

        val progress = PendingYouTubePlaylist("PLremote", 2)
        assertEquals(progress, PendingYouTubePlaylist.decode(progress.encode()))
        assertNull(PendingYouTubePlaylist.decode(""))
        assertNull(PendingYouTubePlaylist.decode("PLremote:-1"))
        assertNull(PendingYouTubePlaylist.decode("PLremote"))
    }
}
