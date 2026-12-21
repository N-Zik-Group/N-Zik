package app.n_zik.android.feature.settings.components.data.space

import java.io.File
import java.io.IOException
import android.app.Application
import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DataLyricsStorageTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `counts UTF-8 lyric text still backed by the write-ahead log`() {
        val file = temporary.newFile("data.db")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            assertTrue(database.enableWriteAheadLogging())
            database.execSQL("CREATE TABLE Lyrics (data TEXT, isEdited INTEGER DEFAULT 0, lastFetchedAt INTEGER)")
            val lyrics = "é".repeat(9_000)
            database.execSQL("INSERT INTO Lyrics (data) VALUES (?)", arrayOf(lyrics))
            database.execSQL("INSERT INTO Lyrics (data, isEdited) VALUES (?, 1)", arrayOf("edited"))
            assertTrue(File("${file.path}-wal").length() > 0L)
            assertEquals(18_000L, measureLyricsTextBytes(file))
        }
    }

    @Test
    fun `distinguishes a database without lyrics from unreadable storage`() {
        val empty = temporary.newFile("empty.db")
        SQLiteDatabase.openOrCreateDatabase(empty, null).use {
            it.execSQL("CREATE TABLE Song (id TEXT)")
        }
        assertEquals(0L, measureLyricsTextBytes(empty))

        val broken = temporary.newFile("broken.db").apply { writeText("not a database".repeat(100)) }
        assertThrows(IOException::class.java) { measureLyricsTextBytes(broken) }
    }

    @Test
    fun `keeps unmigrated lyrics out of the reclaimable cache counter`() {
        val file = temporary.newFile("old.db")
        SQLiteDatabase.openOrCreateDatabase(file, null).use {
            it.execSQL("CREATE TABLE Lyrics (songId TEXT, fixed TEXT, synced TEXT)")
            it.execSQL("INSERT INTO Lyrics VALUES ('id', 'old lyrics', null)")
        }
        assertEquals(0L, measureLyricsTextBytes(file))
    }
}
