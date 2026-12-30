package app.n_zik.android.data.database.writes

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.models.Album
import app.n_zik.android.models.Format
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongAlbumMap
import app.n_zik.android.models.SongArtistMap
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer

/**
 * The contract §10.3 live feature through its real entry point: the [Database] getters hand out
 * the notifying proxies, so a write performed through them - the way every write in the app is
 * performed - reaches [Database.libraryWriteNotifier] with the table's kinds, and a Flow read
 * through the same getter never does. [DatabaseLibraryWritesTest] covers the proxy machinery with
 * fakes; this test proves the wiring itself, so the feature cannot ship dead while it is green.
 *
 * JUnit 4 + [RobolectricTestRunner] through the junit-vintage-engine (the `Room` in-memory
 * database needs an Android context). JUnit 4 test methods cannot be suspend, so the coroutine
 * entry points use runBlocking (same convention as the other real-DB tests).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DatabaseLibraryWritesRealDbTest {

    @Test
    fun artistCoverResponsePreservesConcurrentEdits() = runBlocking {
        val table = Database.artistTable
        val row = Artist(id = "artist", name = "First")
        table.insertIgnore(row)
        table.fillMissingCover(row.id, "remote")
        assertEquals("remote", table.findByIdDirect(row.id)?.thumbnailUrl)
        val edited = row.copy(name = "Updated", thumbnailUrl = "local")
        table.update(edited)
        table.fillMissingCover(row.id, "late response")
        assertEquals(edited, table.findByIdDirect(row.id))
    }


    private lateinit var db: DatabaseInitializer

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries()
            .build()
        // Route [Database] at the in-memory database: the getters then wrap its real DAOs
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
    }

    @After
    fun closeDb() {
        unmockkObject(DatabaseInitializer.Companion)
        Database.libraryWriteNotifier = null
        db.close()
    }

    @Test
    fun `a write through the real getters notifies the table's kinds`() = runBlocking {
        val notified = mutableListOf<List<String>>()
        Database.libraryWriteNotifier = { kinds -> notified += kinds }

        Database.songTable.upsert(Song.makePlaceholder("s-1"))
        assertEquals(listOf(listOf("songs")), notified)

        // The map tables' foreign keys point at the parent rows (Room enforces them in-memory too):
        // seed them through the raw DAOs - not the tracked getters - so the setup stays invisible

        // to the notifier
        db.artistTable.insertIgnore(Artist(id = "a-1"))
        db.albumTable.insertIgnore(Album(id = "al-1"))
        assertEquals(listOf(listOf("songs")), notified)

        // The album/artist map tables: a standalone map write (the client-visible trackCount of an
        // album or artist changes) emits its own family
        Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "s-1", artistId = "a-1"))
        assertEquals(listOf(listOf("songs"), listOf("artists")), notified)

        Database.songAlbumMapTable.upsert(listOf(SongAlbumMap(songId = "s-1", albumId = "al-1", position = null)))
        assertEquals(listOf(listOf("songs"), listOf("artists"), listOf("albums")), notified)

        // A Flow read through the same getter never notifies
        assertEquals(true, Database.songTable.exists("s-1").first())
        assertEquals(3, notified.size)
    }
    @Test
    fun `format metadata updates notify only after commit`() = runBlocking {
        db.songTable.upsert(Song.makePlaceholder("format-1"))
        db.formatTable.upsert(Format(songId = "format-1"))
        val notifications = mutableListOf<Pair<List<String>, Boolean>>()
        Database.libraryWriteNotifier = { kinds ->
            notifications += kinds to db.inTransaction()
        }

        Database.updateExistingFormat("format-1") { it.copy(sampleRate = 48_000) }
        Database.updateExistingFormat("format-1") { null }

        assertEquals(48_000, db.formatTable.findBySongIdDirect("format-1")?.sampleRate)
        assertEquals(listOf(listOf("songs") to false), notifications)
    }

    @Test
    fun `cancellation before the return from Room still publishes the committed write`() = runBlocking {
        val returns = LinkedBlockingQueue<Runnable>()
        val callerDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                returns.add(block)
            }
        }
        val notified = mutableListOf<List<String>>()
        Database.libraryWriteNotifier = { notified += it }

        val writer = launch(callerDispatcher) {
            Database.transaction { songTable.upsert(Song.makePlaceholder("committed")) }
        }
        try {
            checkNotNull(returns.poll(5, TimeUnit.SECONDS)).run()
            val returnFromRoom = checkNotNull(returns.poll(5, TimeUnit.SECONDS))
            assertEquals("committed", db.songTable.findByIdDirect("committed")?.id)
            assertEquals(emptyList<List<String>>(), notified)
            writer.cancel()
            returnFromRoom.run()
            assertEquals(listOf(listOf("songs")), notified)
        } finally {
            writer.cancel()
            while (!writer.isCompleted) {
                checkNotNull(returns.poll(5, TimeUnit.SECONDS)).run()
            }
        }
    }

    @Test
    fun `cancellation inside the Room transaction rolls back without notifying`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val notified = mutableListOf<List<String>>()
        Database.libraryWriteNotifier = { notified += it }
        val writer = launch {
            Database.transaction {
                songTable.upsert(Song.makePlaceholder("rolled-back"))
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        entered.await()
        writer.cancelAndJoin()

        assertEquals(null, db.songTable.findByIdDirect("rolled-back"))
        assertEquals(emptyList<List<String>>(), notified)
    }
}
