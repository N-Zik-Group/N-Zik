package app.n_zik.android.data.migration

import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.tables.SongArtistMapTable
import app.n_zik.android.models.Artist
import app.n_zik.android.models.SongArtistMap
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.data.database.Database

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
internal class NameConvergenceDbTest : NameConvergenceDbTestBase() {
    @Test
    fun sweepBatchesDistinctRemoteIdsAndReplaysLinkOrderIncludingMisses() = runTest {
        insertSong("s", "Zulu")
        val pairs = listOf(
            SongArtistMap("s", "z"),
            SongArtistMap("s", "missing"),
            SongArtistMap("s", "a"),
            SongArtistMap("s", "LOCAL_ARTIST_DEVICE_skip"),
            SongArtistMap("other", "missing"),
        ) + List(498) { SongArtistMap("other", "other$it") }
        val links = object : SongArtistMapTable by db.songArtistMapTable {
            override suspend fun allPairsDirect() = pairs
        }
        val batches = mutableListOf<List<String>>()
        val artists = object : ArtistTable by db.artistTable {
            override suspend fun findByIdsDirect(ids: List<String>): List<Artist> {
                batches += ids
                return listOf(Artist(id = "a", name = "Alpha "), Artist(id = "z", name = "Zulu"))
                    .filter { it.id in ids }
            }
        }

        NameConvergence.runSweep(db.songTable, artists, db.albumTable, links, db.songAlbumMapTable)

        assertEquals(listOf(500, 1), batches.map { it.size })
        assertEquals(listOf("z", "missing", "a"), batches.first().take(3))
        assertEquals("Zulu, Alpha", songArtists("s"))
    }

    @Test
    fun propagateRenameRewritesOnlyLinkedAgreeingCopies() = runBlocking<Unit> {
        insertArtist("UC1", "Aran")
        insertArtist("UC2", "B")
        insertSong("s1", "Aran, B")
        insertLink("s1", "UC1")
        insertLink("s1", "UC2")
        insertSong("s2", "Aran")
        insertLink("s2", "UC1")
        // divergent copy: token differs from the row's name -> left alone
        insertSong("s3", "modified:Aran One")
        insertLink("s3", "UC1")
        // agreeing custom copy: the modified: prefix is kept on replace
        insertSong("s4", "modified:Aran")
        insertLink("s4", "UC1")
        // unlinked copy: the row's rename does not reach it
        insertSong("s5", "Aran")
        insertAlbum("al1", "Aran")
        linkSongToAlbum("s1", "al1")
        // divergent album copy -> left alone
        insertAlbum("al2", "Aran One")
        linkSongToAlbum("s1", "al2")

        val changed = NameConvergence.propagateRename(Database, "UC1", "Aran", "Aran (UK)")

        assertEquals(4, changed) // s1, s2, s4, al1
        assertEquals("Aran (UK), B", songArtists("s1"))
        assertEquals("Aran (UK)", songArtists("s2"))
        assertEquals("modified:Aran One", songArtists("s3"))
        assertEquals("modified:Aran (UK)", songArtists("s4"))
        assertEquals("Aran", songArtists("s5"))
        assertEquals("Aran (UK)", albumAuthors("al1"))
        assertEquals("Aran One", albumAuthors("al2"))
    }

    @Test
    fun propagateRenameIsANoOpWhenNothingAgrees() = runBlocking<Unit> {
        insertArtist("UC1", "Aran (UK)") // the row was already renamed
        insertSong("s1", "Aran (UK)")
        insertLink("s1", "UC1")

        val changed = NameConvergence.propagateRename(Database, "UC1", "Aran", "Aran (UK)")

        assertEquals(0, changed) // no token equals the old name anymore: no write
        assertEquals("Aran (UK)", songArtists("s1"))
    }

    @Test
    fun propagateRenameWithAPrefixedNewNameYieldsCleanCopies() = runBlocking<Unit> {
        // a prefixed row name must never reach a copy: no "modified:" at a token
        // position (cleanPrefix only cuts at the head of a copy)
        insertArtist("UC1", "Aran")
        insertSong("s1", "Aran, B")
        insertLink("s1", "UC1")
        insertAlbum("al1", "Aran")
        linkSongToAlbum("s1", "al1")

        val changed =
            NameConvergence.propagateRename(Database, "UC1", "Aran", "modified:Hatsune Miku")

        assertEquals(2, changed) // s1, al1
        assertEquals("Hatsune Miku, B", songArtists("s1"))
        assertEquals("Hatsune Miku", albumAuthors("al1"))
    }

    @Test
    fun propagateRenameTrimsTrailingSpacesInTheRowNames() = runBlocking<Unit> {
        insertArtist("UC1", "Aran  ")
        insertSong("s1", "Aran, B")
        insertLink("s1", "UC1")

        val changed = NameConvergence.propagateRename(Database, "UC1", "Aran", "Aran (UK)  ")

        assertEquals(1, changed)
        assertEquals("Aran (UK), B", songArtists("s1"))
    }

    @Test
    fun sweepOnAConvergedDatabaseWritesNothing() = runTest {
        insertArtist("UC1", "Aran")
        insertArtist("UC2", "B")
        insertSong("s1", "Aran")
        insertLink("s1", "UC1")
        insertSong("s2", "Aran, B")
        insertLink("s2", "UC1")
        insertLink("s2", "UC2")
        insertAlbum("al1", "Aran")
        linkSongToAlbum("s1", "al1")

        val summary = sweep()
        assertEquals(0, summary.changed) // a converged database: zero writes
        assertEquals(0, summary.unbackedSongs)
        assertEquals(0, summary.unlinkedSongs)
        assertEquals(0, summary.customSongs)
        assertEquals(0, summary.unlinkedAlbums)
        assertEquals(0, summary.inconsistentAlbums)
        assertEquals(0, summary.countMismatchAlbums)
        assertEquals(0, summary.customAlbums)

        assertEquals("Aran", songArtists("s1"))
        assertEquals("Aran, B", songArtists("s2"))
        assertEquals("Aran", albumAuthors("al1"))
    }

    @Test
    fun sweepConvergesCaseDriftFromTheLinkedRow() = runTest {
        insertArtist("UC1", "Aran")
        insertSong("s1", "ARAN")
        insertLink("s1", "UC1")

        assertEquals(1, sweep().changed)

        assertEquals("Aran", songArtists("s1"))
    }

    @Test
    fun sweepSkipsACopyWithAnUnbackedName() = runTest {
        // NoAki has no linked row (missing id): the whole copy is skipped, the
        // playback reconcile repairs the link later
        insertArtist("UC1", "Aran")
        insertSong("s1", "Aran, NoAki")
        insertLink("s1", "UC1")

        val summary = sweep()
        assertEquals(0, summary.changed)
        assertEquals(1, summary.unbackedSongs) // "NoAki" has no linked row

        assertEquals("Aran, NoAki", songArtists("s1"))
    }

    @Test
    fun sweepRepairsAMidStringPrefixLeak() = runTest {
        // matrix: copy "Yunosuke, modified:Hatsune Miku" (leaked prefix at a
        // token position) linked to both rows -> cleaned full list
        insertArtist("UC1", "Yunosuke")
        insertArtist("UC2", "modified:Hatsune Miku")
        insertSong("s1", "Yunosuke, modified:Hatsune Miku")
        insertLink("s1", "UC1")
        insertLink("s1", "UC2")

        assertEquals(1, sweep().changed)

        assertEquals("Yunosuke, Hatsune Miku", songArtists("s1"))
    }

    @Test
    fun sweepAddsMissingLinkedNamesToAPartialList() = runTest {
        // matrix: copy "Aran", links "Aran" + "B" (both valid) -> completed list
        insertArtist("UC1", "Aran")
        insertArtist("UC2", "B")
        insertSong("s1", "Aran")
        insertLink("s1", "UC1")
        insertLink("s1", "UC2")

        assertEquals(1, sweep().changed)

        assertEquals("Aran, B", songArtists("s1"))
    }

    @Test
    fun sweepWipesADuetAndRewritesTheCommaList() = runTest {
        insertArtist("UC_M", "Miyamori Bungaku")
        insertArtist("UC_H", "modified:Hatsune Miku")
        insertSong("s1", "Miyamori Bungaku & Hatsune Miku")
        insertLink("s1", "UC_M")
        insertLink("s1", "UC_H")

        assertEquals(1, sweep().changed)

        assertEquals("Miyamori Bungaku, Hatsune Miku", songArtists("s1"))
    }

    @Test
    fun sweepWritesADuplicatedRowNameOnlyOnce() = runTest {
        insertArtist("UC_B1", "BlackY")
        insertArtist("UC_B2", "BlackY")
        insertSong("s1", "BlackY, BlackY")
        insertLink("s1", "UC_B1")
        insertLink("s1", "UC_B2")

        assertEquals(1, sweep().changed)

        assertEquals("BlackY", songArtists("s1"))
        // idempotent: a second sweep over the repaired copy writes nothing
        assertEquals(0, sweep().changed)
    }

    @Test
    fun sweepIgnoresCustomCopies() = runTest {
        insertArtist("UC1", "Aran (UK)")
        insertSong("s1", "modified:Aran")
        insertLink("s1", "UC1")

        val summary = sweep()
        assertEquals(0, summary.changed)
        assertEquals(1, summary.customSongs) // counted, never touched

        assertEquals("modified:Aran", songArtists("s1"))
    }

    @Test
    fun sweepIgnoresCopiesWithoutAnyLink() = runTest {
        insertArtist("UC1", "Aran")
        insertSong("s1", "Aran") // no SongArtistMap row for s1

        val summary = sweep()
        assertEquals(0, summary.changed)
        assertEquals(1, summary.unlinkedSongs) // no link: nothing to converge against

        assertEquals("Aran", songArtists("s1"))
    }

    @Test
    fun sweepConvergesAnAlbumFromTheNamesSharedByAllItsSongs() = runTest {
        insertArtist("UC1", "Aran (UK)")
        for (id in listOf("s1", "s2", "s3")) {
            insertSong(id, "Aran (UK)")
            insertLink(id, "UC1")
        }
        insertAlbum("al1", "Aran")
        linkSongToAlbum("s1", "al1")
        linkSongToAlbum("s2", "al1", position = 1)
        linkSongToAlbum("s3", "al1", position = 2)

        assertEquals(1, sweep().changed) // only the album copy is stale

        assertEquals("Aran (UK)", albumAuthors("al1"))
    }

    @Test
    fun sweepIgnoresAnAlbumWhoseSongsDoNotShareTheSameArtistSet() = runTest {
        insertArtist("UC1", "Aran (UK)")
        insertArtist("UC2", "B")
        insertSong("s1", "Aran (UK)")
        insertLink("s1", "UC1")
        insertSong("s2", "Aran (UK)")
        insertLink("s2", "UC1")
        insertSong("s3", "Aran (UK), B") // feature: the set differs
        insertLink("s3", "UC1")
        insertLink("s3", "UC2")
        insertAlbum("al1", "Aran")
        linkSongToAlbum("s1", "al1")
        linkSongToAlbum("s2", "al1", position = 1)
        linkSongToAlbum("s3", "al1", position = 2)

        val summary = sweep()
        assertEquals(0, summary.changed)
        assertEquals(1, summary.inconsistentAlbums) // the songs disagree on linked names

        assertEquals("Aran", albumAuthors("al1"))
    }

    @Test
    fun sweepSilentlyIgnoresAnAlbumWithAnUnlinkedSong() = runTest {
        insertArtist("UC1", "Aran (UK)")
        insertSong("s1", "Aran (UK)")
        insertLink("s1", "UC1")
        insertSong("s2", "Aran (UK)") // linked to no artist
        insertAlbum("al1", "Aran")
        linkSongToAlbum("s1", "al1")
        linkSongToAlbum("s2", "al1", position = 1)

        val summary = sweep()
        assertEquals(0, summary.changed)
        assertEquals(1, summary.unlinkedAlbums) // one song has no linked rows

        assertEquals("Aran", albumAuthors("al1"))
    }

    @Test
    fun sweepIsIdempotent() = runTest {
        insertArtist("UC1", "Aran")
        insertSong("s1", "ARAN")
        insertLink("s1", "UC1")

        assertEquals(1, sweep().changed)
        assertEquals("Aran", songArtists("s1"))
        assertEquals(0, sweep().changed) // converged: the second run writes nothing
        assertEquals("Aran", songArtists("s1"))
    }
}
