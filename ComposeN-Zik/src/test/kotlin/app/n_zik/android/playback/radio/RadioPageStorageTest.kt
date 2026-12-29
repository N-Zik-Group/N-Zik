package app.n_zik.android.playback.radio

import java.util.concurrent.ConcurrentLinkedQueue

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.writes.applyMissingAlbumYear
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.streaming.CommittedExplicitMarker
import app.n_zik.android.playback.services.streaming.provisionalExplicitMarker
import app.n_zik.android.playback.services.streaming.readCommittedPlaybackMarkers
import app.n_zik.innertube.Innertube

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RadioPageStorageTest {
    private lateinit var db: DatabaseInitializer
    private val statements = ConcurrentLinkedQueue<String>()

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .setQueryCallback({ sql, _ -> statements.add(sql) }, { it.run() })
            .build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
    }

    @After
    fun cleanup() {
        unmockkObject(DatabaseInitializer.Companion)
        db.close()
    }

    private fun item(id: String, title: String, extras: Bundle? = null) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist("Incoming").setExtras(extras).build())
        .build()

    private fun songReads() = statements.count { it.startsWith("SELECT DISTINCT * FROM Song WHERE id ") }

    private fun track(id: String, albumId: String, title: String, year: Int? = null): MediaItem {
        val extras = Bundle().apply { putString("albumId", albumId) }
        val metadata = MediaMetadata.Builder().setTitle(id).setArtist("Artist")
            .setAlbumTitle(title).setReleaseYear(year).setExtras(extras).build()
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(metadata).build()
    }

    private fun albumPage(year: String? = "2024") = Innertube.PlaylistOrAlbumPage(
        title = "Remote title",
        authors = null,
        year = year,
        thumbnail = null,
        url = "https://example.org/album",
        songsPage = null,
        otherVersions = null,
        description = null,
        otherInfo = null,
    )

    // JUnit 4 waits for the real Room read and update before comparing the whole album.
    @Test
    fun `a late year response preserves newer edits and the current bookmark`() = runBlocking<Unit> {
        val requested = Album(id = "a", title = "Original", authorsText = "Artist")
        db.albumTable.insertIgnore(requested)
        val edited = requested.copy(title = "Edited", bookmarkedAt = 42L, position = 3, rating = 4f)
        db.albumTable.upsert(edited)
        val response = albumPage()
        Database.applyMissingAlbumYear(requested, response) { true }
        val actual = checkNotNull(db.albumTable.findByIdDirect(requested.id))
        assertTrue((actual.timestamp ?: 0L) > 0L)
        assertEquals(edited.copy(year = "2024", shareUrl = response.url, timestamp = actual.timestamp), actual)

        val custom = Album(id = "b", title = MODIFIED_PREFIX + "Custom", shareUrl = "custom")
        db.albumTable.insertIgnore(custom)
        Database.applyMissingAlbumYear(custom, response) { true }
        assertEquals(custom.title, db.albumTable.findByIdDirect(custom.id)?.title)
    }

    // JUnit 4 checks the real table after each delayed response has completed.
    @Test
    fun `a late year response skips deleted and already resolved albums and an inactive profile`() = runBlocking<Unit> {
        val requested = Album(id = "a", title = "Original")
        db.albumTable.insertIgnore(requested)
        val response = albumPage()
        Database.applyMissingAlbumYear(requested, albumPage("  ")) { true }
        assertEquals(requested, db.albumTable.findByIdDirect(requested.id))
        var active = true
        Database.applyMissingAlbumYear(requested, response) { active.also { active = false } }
        assertEquals(requested, db.albumTable.findByIdDirect(requested.id))
        val resolved = requested.copy(year = "1999")
        db.albumTable.upsert(resolved)
        Database.applyMissingAlbumYear(requested, response) { true }
        assertEquals(resolved, db.albumTable.findByIdDirect(requested.id))
        db.albumTable.deleteById(requested.id)
        Database.applyMissingAlbumYear(requested, response) { true }
        assertNull(db.albumTable.findByIdDirect(requested.id))
    }

    // JUnit 4 waits for Room to commit before verifying the dispatched album rows.
    @Test
    fun `year lookups run after commit once per album and use only final missing years`() = runBlocking<Unit> {
        val requested = mutableListOf<Album>()
        val page = listOf(
            track("one", "a", "Initial"),
            track("two", "b", "Initially missing"),
            track("three", "c", "Other"),
            track("four", "a", "Final"),
            track("five", "b", "Resolved", 2021),
            track("six", "b", "Still resolved"),
        )
        Database.insertRadioPage(page) {
            assertFalse(db.openHelper.writableDatabase.inTransaction())
            requested.add(it)
        }
        assertEquals(listOf("a", "c"), requested.map(Album::id))
        assertEquals("Final", requested.first().title)
        assertEquals("2021", db.albumTable.findByIdDirect("b")?.year)
        requested.forEach { assertEquals(db.albumTable.findByIdDirect(it.id), it) }
    }

    // JUnit 4 must observe the SQL failure and its rollback before checking for leaked requests.
    @Test
    fun `a later rejected song rolls back the album without launching a year lookup`() = runBlocking<Unit> {
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_song BEFORE INSERT ON Song WHEN NEW.id = 'fail' " +
                "BEGIN SELECT RAISE(ABORT, 'reject radio song'); END",
        )
        val requested = mutableListOf<Album>()
        val failure = runCatching {
            Database.insertRadioPage(listOf(track("one", "a", "Rolled back"), item("fail", "Rejected"))) {
                requested.add(it)
            }
        }.exceptionOrNull()
        assertTrue(failure?.message.orEmpty().contains("reject radio song"))
        assertTrue(requested.isEmpty())
        assertNull(db.albumTable.findByIdDirect("a"))
        assertNull(db.songTable.findByIdDirect("one"))
    }

    // JUnit 4 joins the cancelled page before checking that no other lookups escaped.
    @Test
    fun `a changed profile or cancelled caller stops the remaining year requests`() = runBlocking<Unit> {
        val page = listOf(track("one", "a", "First"), track("two", "b", "Second"))
        val requested = mutableListOf<String>()
        Database.insertRadioPage(page, isCurrent = { false }) { error("Inactive profile") }
        assertNull(db.songTable.findByIdDirect("one"))
        var current = true
        Database.insertRadioPage(page, isCurrent = { current }) {
            requested.add(it.id)
            current = false
        }
        assertEquals(listOf("a"), requested)
        requested.clear()
        val cancelled = launch {
            Database.insertRadioPage(page) {
                requested.add(it.id)
                cancel()
            }
        }
        cancelled.join()
        assertTrue(cancelled.isCancelled)
        assertEquals(listOf("a"), requested)
    }

    // JUnit 4 synchronously compares the original autocommitted calls with the atomic page.
    @Test
    fun `a page reads each batch once and matches sequential merges including explicit and repeated titles`() =
        runBlocking<Unit> {
            val ids = List(501) { "song-$it" }
            val page = ids.map { item(it, "Title $it") } +
                item(ids.first(), "Replacement") + item(ids.last(), "Updated")
            val protectedSong = Song.makePlaceholder(ids.first()).copy(
                title = EXPLICIT_PREFIX + "Stored", likedAt = 42L, durationText = "3:07",
            ).apply { playCount = 17 }
            db.songTable.insertIgnore(protectedSong)
            statements.clear()
            with(Database) {
                val latest = readCommittedPlaybackMarkers(page.map(MediaItem::mediaId))
                for (entry in page) {
                    val protect = latest[entry.mediaId] == CommittedExplicitMarker.Explicit &&
                        entry.provisionalExplicitMarker() != true
                    insertIgnore(entry, autoFix = true, preparedArtwork = null, reconcileExistingIdentity = !protect)
                }
            }
            assertEquals(504, songReads())
            val reference = db.songTable.findByIdsDirect(ids).associateBy(Song::id)
            db.songTable.deleteAll()
            db.songTable.insertIgnore(protectedSong)
            statements.clear()
            Database.insertRadioPage(emptyList())
            assertEquals(0, songReads())
            Database.insertRadioPage(page)
            assertEquals(2, songReads())
            val actual = db.songTable.findByIdsDirect(ids).associateBy(Song::id)
            assertEquals(reference, actual)
            assertEquals(protectedSong.title, actual.getValue(ids.first()).title)
            assertEquals(17, actual.getValue(ids.first()).playCount)
            assertEquals("Updated", actual.getValue(ids.last()).title)
        }

    // JUnit 4 synchronously inspects Room statements after the final credit write.
    @Test
    fun `credit batches deduplicate reads and links while keeping stored names in incoming order`() = runBlocking<Unit> {
        val ids = List(501) { "UC_$it" }
        val credits = ids + ids.take(99)
        db.artistTable.insertIgnore(Artist(ids.first(), "Stored artist"))
        val extras = Bundle().apply {
            putStringArrayList("artistIds", ArrayList(credits))
            putStringArrayList("artistNames", ArrayList(credits.map { "Name $it" }))
        }
        val direct = "SELECT DISTINCT * FROM Artist WHERE id ="
        Database.transaction {
            for (id in credits) artistTable.findByIdDirect(id)
        }
        assertEquals(600, statements.count { it.startsWith(direct) })
        statements.clear()
        val namesOnly = Bundle().apply { putStringArrayList("artistNames", arrayListOf("Unlinked artist")) }
        Database.insertRadioPage(listOf(item("song", "First", extras), item("song", "Replacement", namesOnly)))
        assertEquals(0, statements.count { it.startsWith(direct) })
        assertEquals(0, statements.count { it.startsWith("SELECT DISTINCT Artist.* FROM SongArtistMap") })
        assertEquals(2, statements.count { it.startsWith("SELECT * FROM Artist WHERE id IN") })
        val byline = listOf("Stored artist") + ids.drop(1).map { "Name $it" }
        assertEquals(byline.joinToString(", "), db.songTable.findByIdDirect("song")?.artistsText)
        assertEquals(ids.toSet(), db.songArtistMapTable.pairsBySongIdDirect("song").map { it.artistId }.toSet())
    }
}
