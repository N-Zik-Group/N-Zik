package app.n_zik.android.database

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.database.PlaylistSourceState
import app.n_zik.android.core.database.migration.v40to49.From45To46Migration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class From45To46MigrationTest {
    @Test
    fun `migration preserves all legacy playlists and occurrence IDs without choosing a mirror`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "playlist-source-upgrade-test"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(45) {
                override fun onCreate(db: SupportSQLiteDatabase) = applySchemaFixture(db, loadSchemaFixture(45))
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        context.deleteDatabase(name)
        try {
            factory.create(config).use { helper ->
                val db = helper.writableDatabase
                db.execSQL("""
                    INSERT INTO Playlist (id, name, browseId, isEditable, isYoutubePlaylist)
                    VALUES (1, 'Copy', 'PLsame', 1, 0), (2, 'Bookmark', 'VLPLsame', 1, 1)
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO Song (id, title, totalPlayTimeMs, playCount) VALUES ('song', 'Track', 0, 0)
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO SongPlaylistMap (songId, playlistId, position, setVideoId)
                    VALUES ('song', 1, 3, 'local-occurrence'), ('song', 2, 7, 'remote-occurrence')
                """.trimIndent())
            }
            val db = Room.databaseBuilder(context, DatabaseInitializer::class.java, name)
                .addMigrations(From45To46Migration).openHelperFactory(factory).build()
            try {
                // JUnit uses a synchronous entrypoint for suspend Room assertions.
                runBlocking {
                    val rows = db.playlistTable.getAll().associateBy { it.id }
                    val copy = rows.getValue(1L)
                    val bookmark = rows.getValue(2L)
                    assertEquals("Copy", copy.name)
                    assertEquals(true, bookmark.isYoutubePlaylist)
                    assertNull(db.playlistSourceStateTable.find(copy.id))
                    assertNull(db.playlistSourceStateTable.find(bookmark.id))
                    val copyTrack = db.songPlaylistMapTable.mappingsByPosition(copy.id).single()
                    val bookmarkedTrack = db.songPlaylistMapTable.mappingsByPosition(bookmark.id).single()
                    assertEquals("local-occurrence" to 3, copyTrack.setVideoId to copyTrack.position)
                    assertEquals("remote-occurrence" to 7, bookmarkedTrack.setVideoId to bookmarkedTrack.position)

                    db.playlistSourceStateTable.upsert(PlaylistSourceState(2, "VLPLsame", null, "account", "PLsame"))
                    assertEquals(bookmark, db.playlistSourceStateTable.findMirror("account", "PLsame"))
                    db.playlistTable.delete(bookmark)
                    assertNull(db.playlistSourceStateTable.find(bookmark.id))
                    assertEquals(copyTrack, db.songPlaylistMapTable.mappingsByPosition(copy.id).single())
                }
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
