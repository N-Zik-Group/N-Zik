package app.n_zik.android.database

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.database.migration.v40to49.From44To45Migration
import app.n_zik.android.core.database.migration.v40to49.From45To46Migration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class From44To45MigrationTest {
    @Test
    fun `existing playlist and listening state survive episode source migration`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "podcast-source-upgrade-test"
        val factory = FrameworkSQLiteOpenHelperFactory()
        context.deleteDatabase(name)
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(44) {
                override fun onCreate(db: SupportSQLiteDatabase) = applySchemaFixture(db, loadSchemaFixture(44))
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        factory.create(config).use { helper ->
            val db = helper.writableDatabase
            db.execSQL("INSERT INTO Playlist (id, name, isEditable, isYoutubePlaylist, isAutoSync, position) VALUES (1, 'Ordinary playlist', 1, 0, 0, 2)")
            db.execSQL("INSERT INTO Song (id, title, likedAt, totalPlayTimeMs, playCount) VALUES ('episode', 'My episode', 11, 2200, 3)")
            db.execSQL("INSERT INTO SongPlaylistMap (songId, playlistId, position) VALUES ('episode', 1, 0)")
            db.execSQL("INSERT INTO Playlist (id, name, isEditable, isYoutubePlaylist, isAutoSync, position, browseId) VALUES (2, 'Podcast', 0, 0, 0, 3, 'MPSPshow'), (3, 'Another podcast', 0, 0, 0, 4, 'MPSPother')")
            db.execSQL("INSERT INTO Song (id, title, totalPlayTimeMs, playCount) VALUES ('known', 'Known episode', 0, 0), ('ambiguous', 'Ambiguous episode', 0, 0)")
            db.execSQL("INSERT INTO SongPlaylistMap (songId, playlistId, position) VALUES ('known', 2, 0), ('ambiguous', 2, 1), ('ambiguous', 3, 0)")
            db.execSQL("INSERT INTO Playlist (id, name, isEditable, isYoutubePlaylist, isAutoSync, position, browseId) VALUES (4, 'Editable copy', 1, 0, 0, 5, 'MPSPcopy')")
            db.execSQL("INSERT INTO SongPlaylistMap (songId, playlistId, position) VALUES ('episode', 4, 0)")
        }

        val db = Room.databaseBuilder(context, DatabaseInitializer::class.java, name)
            .addMigrations(From44To45Migration, From45To46Migration).openHelperFactory(factory)
            .allowMainThreadQueries().build()
        try {
            // JUnit uses a synchronous entrypoint for suspend Room assertions.
            runBlocking {
                val before = db.songPlaylistMapTable.songsByPositionDirect(1).single()
                assertNull(before.podcastBrowseId)
                assertEquals("My episode", before.title)
                assertEquals(11L, before.likedAt)
                assertEquals(2200L, before.totalPlayTimeMs)
                assertEquals(3, before.playCount)
                assertEquals("MPSPshow", db.songTable.findByIdDirect("known")?.podcastBrowseId)
                assertNull(db.songTable.findByIdDirect("ambiguous")?.podcastBrowseId)

                assertEquals(1, db.songTable.setPodcastSourceIfMissing(before.id, "MPSPoriginal"))
                assertEquals(0, db.songTable.setPodcastSourceIfMissing(before.id, "MPSPdifferent"))
                val after = db.songPlaylistMapTable.songsByPositionDirect(1).single()
                assertEquals(before.copy(podcastBrowseId = "MPSPoriginal"), after)
                assertEquals(3, after.playCount)
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
