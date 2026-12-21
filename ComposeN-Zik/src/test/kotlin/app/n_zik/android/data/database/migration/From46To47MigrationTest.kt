package app.n_zik.android.data.database.migration

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.backup.openBackupFixture
import app.n_zik.android.models.Event
import app.n_zik.android.models.HistoryAddition
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.writes.LibraryBackupSchema

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class From46To47MigrationTest {
    @Test
    fun `restore keeps old listens unattributed and separates additions by profile`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = Database.fileNameForProfile("historyMigration")
        val other = Database.fileNameForProfile("historyOther")
        val file = context.getDatabasePath(name)
        val backup = context.cacheDir.resolve("history-v46.db")
        suspend fun withDatabase(databaseName: String, block: suspend (DatabaseInitializer) -> Unit) {
            val database = Room.databaseBuilder(context, DatabaseInitializer::class.java, databaseName)
                .allowMainThreadQueries().build()
            try {
                block(database)
            } finally {
                database.close()
            }
        }
        context.deleteDatabase(name)
        context.deleteDatabase(other)
        try {
            file.parentFile?.mkdirs()
            openBackupFixture(context, file, version = 46).use { db ->
                db.execSQL("INSERT INTO Song (id, title, totalPlayTimeMs, playCount, likedAt) VALUES ('s', 'Song', 50000000, 1000, 100)")
                db.execSQL("INSERT INTO Playlist (id, name, isEditable) VALUES (9, 'Playlist', 1)")
                db.execSQL("INSERT INTO SongPlaylistMap (songId, playlistId, position) VALUES ('s', 9, 0)")
                db.execSQL("""
                    WITH RECURSIVE times(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM times WHERE n < 1000)
                    INSERT INTO Event (songId, timestamp, playTime) SELECT 's', n, 50000 FROM times
                """.trimIndent())
                LibraryBackupSchema.validate(context, db)
            }
            file.copyTo(backup, overwrite = true)
            // Room must also accept a restored copy without destructive fallback.
            context.deleteDatabase(name)
            backup.copyTo(file)
            // JUnit needs a synchronous entry point to await Room flows.
            runBlocking {
                withDatabase(name) { db ->
                    val table = db.eventTable
                    assertEquals(1000L, table.countAll().first())
                    // The limit counts daily sources. All 1,000 plays belong to the same group.
                    val group = table.recentWithSong(1).first()
                    assertEquals(1000, group.size)
                    assertTrue(group.all { it.event.sourcePage == null && it.event.sourceSection == null })
                    val last = group.first()
                    assertEquals(1000L, last.event.timestamp)
                    assertEquals(50000L, last.event.playTime)
                    assertNull(last.event.sourceType)
                    assertNull(last.event.sourceId)
                    assertEquals(100L, last.song.likedAt)
                    assertTrue(table.historyAdditions(10).first().isEmpty())
                    table.insertIgnore(Event(songId = "s", timestamp = 2000, playTime = 50000, sourceType = "album", sourceId = "A"))
                    table.insertAdditions(listOf(HistoryAddition(songId = "s", timestamp = 3000, sourceType = "favorites")))
                    assertEquals(1001L, table.countAll().first())
                    assertEquals(1002L, table.countHistoryEntries().first())
                }
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    assertEquals(48, db.version)
                    LibraryBackupSchema.validate(context, db)
                }
                withDatabase(other) { db ->
                    assertEquals(0L, db.eventTable.countAll().first())
                    assertTrue(db.eventTable.historyAdditions(10).first().isEmpty())
                }
                withDatabase(name) { db ->
                    val table = db.eventTable
                    val addition = table.historyAdditions(10).first().single().addition
                    assertEquals("favorites", addition.sourceType)
                    table.deleteHistoryAddition(addition.id)
                    assertTrue(table.historyAdditions(10).first().isEmpty())
                    assertEquals("A", table.recentWithSong(1).first().single().event.sourceId)
                    table.insertAdditions(listOf(addition))
                    table.deleteAll()
                    assertEquals(0L, table.countHistoryEntries().first())
                    assertEquals(0L, table.countAll().first())
                    assertTrue(table.historyAdditions(10).first().isEmpty())
                    assertEquals(100L, db.songTable.getLikedAt("s"))
                    assertEquals(1, db.songPlaylistMapTable.mappingsByPosition(9).size)
                }
            }
        } finally {
            context.deleteDatabase(name)
            context.deleteDatabase(other)
            backup.delete()
        }
    }
}
