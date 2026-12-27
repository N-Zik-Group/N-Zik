package app.n_zik.android.data.database.writes

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.Database
import app.n_zik.android.models.Song

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UpdatePositionsTest {
    private lateinit var room: DatabaseInitializer
    private val savedNotifier = Database.libraryWriteNotifier
    private val notifications = mutableListOf<Pair<List<String>, Boolean>>()
    private val ids = listOf("first", "second", "third", "untouched")

    @Before
    fun openDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        room = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries()
            .build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns room
        Database.libraryWriteNotifier = { kinds -> notifications += kinds to room.inTransaction() }
    }

    @After
    fun closeDatabase() {
        Database.libraryWriteNotifier = savedNotifier
        unmockkObject(DatabaseInitializer.Companion)
        room.close()
    }

    private suspend fun seedSongs() {
        ids.forEachIndexed { index, id ->
            room.songTable.insertIgnore(Song.makePlaceholder(id).copy(position = index))
        }
    }

    private suspend fun positions() = ids.map { id ->
        checkNotNull(room.songTable.findByIdDirect(id)).position
    }

    // JUnit 4 needs a synchronous entry point for the suspending Room operations.
    @Test
    fun `publishes once after the complete order commits`() = runBlocking {
        seedSongs()
        Database.awaitWriteBatch {
            updatePositions(listOf("third", "first", "second")) { id, index ->
                songTable.updatePosition(id, index)
            }
        }

        assertEquals(listOf(1, 2, 0, 3), positions())
        assertEquals(listOf(listOf("songs") to false), notifications)
    }

    @Test
    fun `a failure midway leaves every position unchanged and publishes nothing`() = runBlocking {
        seedSongs()
        val failure = IllegalStateException("Interrupted reorder")
        val thrown = runCatching {
            Database.awaitWriteBatch {
                updatePositions(listOf("third", "first", "second")) { id, index ->
                    if (index == 1) throw failure
                    songTable.updatePosition(id, index)
                }
            }
        }.exceptionOrNull()

        assertTrue(thrown is IllegalStateException)
        assertEquals(failure.message, thrown?.message)
        assertEquals(listOf(0, 1, 2, 3), positions())
        assertTrue(notifications.isEmpty())
    }

    @Test
    fun `an empty order does not write or publish anything`() = runBlocking {
        seedSongs()
        Database.awaitWriteBatch {
            updatePositions(emptyList<String>()) { _, _ -> error("Unexpected update") }
        }
        assertEquals(listOf(0, 1, 2, 3), positions())
        assertTrue(notifications.isEmpty())
    }
}
