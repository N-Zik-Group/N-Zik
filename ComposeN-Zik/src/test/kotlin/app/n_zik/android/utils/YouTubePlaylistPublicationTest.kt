package app.n_zik.android.utils

import app.n_zik.innertube.InnertubeHttpException
import io.ktor.http.HttpStatusCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class YouTubePlaylistPublicationTest {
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
