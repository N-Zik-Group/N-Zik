package app.n_zik.android.app.navigation.tabs.collection

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.database.ImportSong
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SmartTrashSongDeletionTest {
    @Test
    fun `removing a snapshot leaves empty playlists and unrelated import records intact`() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java).build()
        try {
            mockkObject(DatabaseInitializer.Companion)
            every { DatabaseInitializer.Instance } returns db
            try {
                val selected = Song.makePlaceholder("selected")
                val unrelated = Song.makePlaceholder("provider-import")
                val selectedPlaylist = Playlist(id = 1, name = "Selected membership")
                val emptyPlaylist = Playlist(id = 2, name = "Empty playlist")
                db.songTable.insertIgnore(selected)
                db.songTable.insertIgnore(unrelated)
                db.playlistTable.insertIgnore(selectedPlaylist)
                db.playlistTable.insertIgnore(emptyPlaylist)
                db.songPlaylistMapTable.map(selected.id, selectedPlaylist.id)
                db.importSongTable.insert(ImportSong(originalId = unrelated.id, position = 4))

                Database.deleteSmartTrashSongRows(listOf(selected))

                assertNull(db.songTable.findByIdDirect(selected.id))
                assertEquals(emptyList<Song>(), db.songPlaylistMapTable.songsByPositionDirect(selectedPlaylist.id))
                assertEquals(setOf(1L, 2L), db.playlistTable.getAll().map(Playlist::id).toSet())
                assertEquals(unrelated, db.songTable.findByIdDirect(unrelated.id))
                assertEquals(4, db.importSongTable.getPositionGlobal(unrelated.id))
            } finally {
                unmockkObject(DatabaseInitializer.Companion)
            }
        } finally {
            db.close()
        }
    }
}
