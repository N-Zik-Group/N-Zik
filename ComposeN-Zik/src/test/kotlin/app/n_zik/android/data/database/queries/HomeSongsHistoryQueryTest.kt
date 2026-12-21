package app.n_zik.android.data.database.queries

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.models.Event
import app.n_zik.android.models.HistoryAddition
import app.n_zik.android.models.Song
import app.n_zik.android.core.database.DatabaseInitializer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeSongsHistoryQueryTest {
    // JUnit needs a synchronous entry point for the suspend Room DAO calls.
    @Test
    fun `only played songs appear once ordered by most recent play`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java).build()
        try {
            val events = db.eventTable
            listOf("first", "second", "added", "unplayed").forEach { id ->
                db.songTable.upsert(Song.makePlaceholder(id))
            }
            db.songTable.upsert(Song.makePlaceholder("blocked").copy(likedAt = -1L))
            events.insertAdditions(listOf(HistoryAddition(songId = "added", timestamp = 60, sourceType = "favorites")))
            suspend fun listen(id: String, at: Long) {
                events.insertIgnore(Event(songId = id, timestamp = at, playTime = 5000))
            }
            listen("first", 10)
            listen("second", 20)
            listen("blocked", 50)
            assertEquals(listOf("second", "first"), events.songsByLastPlayed().first().map(Song::id))
            listen("first", 30)
            assertEquals(listOf("first", "second"), events.songsByLastPlayed().first().map(Song::id))
            events.deleteBySongIds(listOf("first"))
            assertEquals(listOf("second"), events.songsByLastPlayed().first().map(Song::id))
        } finally {
            db.close()
        }
    }
}
