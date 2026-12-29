package app.n_zik.android.feature.library.playlists.components

import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistContent
import app.n_zik.android.models.Song

class PlaylistLinkImportTest {
    private val first = Song.makePlaceholder("first").copy(likedAt = -1L, totalPlayTimeMs = 80L)
    private val second = Song.makePlaceholder("second")
    private val source = OnlinePlaylistContent("Title", null, null, listOf(first, second, first))

    @Test
    fun `missing partial unrated and empty collections never reach the destination`() {
        val cases = listOf(
            null to PlaylistLinkImportResult.Unavailable,
            source.copy(songs = null) to PlaylistLinkImportResult.Incomplete,
            source.copy(songsRatingUnknownIds = setOf(first.id)) to PlaylistLinkImportResult.Incomplete,
            source.copy(songs = emptyList()) to PlaylistLinkImportResult.Empty,
        )
        for ((content, expected) in cases) {
            assertEquals(expected, content.importCompleteSongs(false) { _, _ -> error("Unexpected write") })
        }
    }

    @Test
    fun `saving keeps occurrences in order and reports a rejected write`() {
        var writes = 0
        val result = source.importCompleteSongs(false) { collection, songs ->
            writes++
            assertSame(source, collection)
            assertEquals(listOf("first", "second", "first"), songs.map(Song::id))
            assertEquals(listOf(-1L, null, -1L), songs.map(Song::likedAt))
            assertTrue(songs.all { it.totalPlayTimeMs == 1L })
            false
        }
        assertEquals(1, writes)
        assertEquals(PlaylistLinkImportResult.Failed, result)
        assertEquals(80L, first.totalPlayTimeMs)
    }

    @Test
    fun `liking an import applies a single timestamp and cancellation propagates`() {
        val result = source.importCompleteSongs(true) { _, songs ->
            val timestamp = requireNotNull(songs.first().likedAt)
            assertTrue(timestamp > 0L)
            assertTrue(songs.all { it.likedAt == timestamp })
            true
        }
        assertEquals(PlaylistLinkImportResult.Imported, result)

        val cancelled = CancellationException("Import cancelled")
        assertSame(cancelled, assertThrows(CancellationException::class.java) {
            source.importCompleteSongs(true) { _, _ -> throw cancelled }
        })
    }
}
