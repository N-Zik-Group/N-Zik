package app.n_zik.android.data.migration

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before

import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongAlbumMap
import app.n_zik.android.models.SongArtistMap

internal abstract class NameConvergenceDbTestBase {
    protected lateinit var db: DatabaseInitializer
        private set

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries()
            .build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
    }

    @After
    fun closeDb() {
        unmockkAll()
        db.close()
    }

    protected fun insertSong(id: String, artistsText: String?) = runBlocking<Unit> {
        db.songTable.upsert(
            Song(
                id = id,
                title = "Song $id",
                artistsText = artistsText,
                durationText = null,
                thumbnailUrl = null,
            )
        )
    }

    protected fun insertArtist(id: String, name: String) = runBlocking<Unit> {
        db.artistTable.upsert(Artist(id = id, name = name))
    }

    protected fun insertLink(songId: String, artistId: String) = runBlocking<Unit> {
        db.songArtistMapTable.insertIgnore(SongArtistMap(songId, artistId))
    }

    protected fun insertAlbum(id: String, authorsText: String?) = runBlocking<Unit> {
        db.albumTable.upsert(Album(id = id, title = "Album $id", authorsText = authorsText))
    }

    protected fun linkSongToAlbum(songId: String, albumId: String, position: Int = 0) = runBlocking<Unit> {
        db.songAlbumMapTable.upsert(listOf(SongAlbumMap(songId, albumId, position)))
    }

    protected fun songArtists(id: String): String? = runBlocking { db.songTable.findByIdDirect(id)?.artistsText }

    protected fun albumAuthors(id: String): String? = runBlocking { db.albumTable.findByIdDirect(id)?.authorsText }

    /** Runs the real sweep core against the in-memory DAOs. */
    protected suspend fun sweep(): ConvergenceSummary =
        NameConvergence.runSweep(
            songTable = db.songTable,
            artistTable = db.artistTable,
            albumTable = db.albumTable,
            songArtistMapTable = db.songArtistMapTable,
            songAlbumMapTable = db.songAlbumMapTable,
        )
}
