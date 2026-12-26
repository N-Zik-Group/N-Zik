package app.n_zik.android.data.matching

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.writes.PlaylistInsertionTestBase
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
internal class AlbumMatchTransactionTest : PlaylistInsertionTestBase() {
    private val source = Song.makePlaceholder("imported").copy(likedAt = 1234L, totalPlayTimeMs = 321L)
    private val match = Innertube.SongItem(
        info = Innertube.Info("Title", NavigationEndpoint.Endpoint.Watch(videoId = "abcdefghijk")),
        authors = null,
        album = null,
        durationText = "1:30",
        thumbnail = null,
    )

    private suspend fun seed() {
        db.playlistTable.insert(playlist)
        db.songTable.upsert(source)
        db.songPlaylistMapTable.mapAtPosition(source.id, playlist.id, 4)
    }

    // The JUnit entry must wait for the real Room commit before verifying the restored position.
    @Test
    fun replacementRestoresPlaylistPositionAndSongValues() = runBlocking<Unit> {
        seed()
        Database.transaction {
            val result = applySongMatch(source, match, 17, "Test") { id ->
                songPlaylistMapTable.updatePosition(playlist.id, id, 9)
            }
            assertEquals(SongMatchOutcome.Matched, result)
        }
        val saved = requireNotNull(db.songTable.findByIdDirect(match.key))
        assertEquals(17, saved.position)
        assertEquals(source.totalPlayTimeMs, saved.totalPlayTimeMs)
        assertEquals(source.likedAt, saved.likedAt)
        assertEquals(9, db.songPlaylistMapTable.findPositionOf(match.key, playlist.id))
    }

    // The JUnit entry must finish the Room merge before the fixture closes its database.
    @Test
    fun existingMatchMergesWithoutCallingReplacementHook() = runBlocking<Unit> {
        seed()
        db.songTable.upsert(Song.makePlaceholder(match.key))
        Database.transaction {
            val result = applySongMatch(source, match, 17, "Test") { fail("Unexpected replacement") }
            assertEquals(SongMatchOutcome.Merged, result)
        }
        assertNull(db.songTable.findByIdDirect(source.id))
        assertEquals(source.likedAt, db.songTable.findByIdDirect(match.key)?.likedAt)
        assertEquals(4, db.songPlaylistMapTable.findPositionOf(match.key, playlist.id))
    }

    // Wait for the cancelled Room transaction to roll back before the synchronous assertions.
    @Test
    fun cancellationRollsBackSongAndMapping() = runBlocking<Unit> {
        seed()
        try {
            Database.transaction {
                applySongMatch(source, match, 17, "Test") { throw CancellationException("cancel") }
            }
            fail("Transaction did not rethrow cancellation")
        } catch (_: CancellationException) {
            assertEquals(source.id, db.songTable.findByIdDirect(source.id)?.id)
            assertNull(db.songTable.findByIdDirect(match.key))
            assertEquals(4, db.songPlaylistMapTable.findPositionOf(source.id, playlist.id))
        }
    }
}
