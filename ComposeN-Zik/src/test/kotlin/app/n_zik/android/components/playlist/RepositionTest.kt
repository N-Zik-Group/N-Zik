package app.n_zik.android.components.playlist

import android.app.Application
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.utils.Shuffler
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@UnstableApi
// runBlocking bridges JUnit entrypoints to the suspend Room APIs.
class RepositionTest {
    private lateinit var db: DatabaseInitializer
    private val owner = ProfileStorageIdentity("default", "shuffle-profile")

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries().build()
        mockkObject(DatabaseInitializer.Companion, ProfileWorkOwner)
        every { DatabaseInitializer.Instance } returns db
        every { ProfileWorkOwner.isBound(context, owner) } returns true
        mockkStatic(::appContext)
        every { appContext() } returns context
    }

    @After fun cleanup() {
        unmockkStatic(::appContext)
        unmockkObject(DatabaseInitializer.Companion, ProfileWorkOwner)
        db.close()
    }

    @Test fun `shuffle requires two songs and returns after Room commits the positions`() = runBlocking {
        val playlistId = db.playlistTable.insert(Playlist(name = "Shuffle test"))
        assertEquals(0, Shuffler.positions(playlistId, owner))

        db.songTable.insertIgnore(Song.makePlaceholder("first"))
        db.songPlaylistMapTable.mapAtPosition("first", playlistId, 9, "first-occurrence")
        assertEquals(0, Shuffler.positions(playlistId, owner))
        assertEquals(9, db.songPlaylistMapTable.findPositionOf("first", playlistId))

        db.songTable.insertIgnore(Song.makePlaceholder("second"))
        db.songPlaylistMapTable.mapAtPosition("second", playlistId, 14, "second-occurrence")
        assertEquals(2, Shuffler.positions(playlistId, owner))

        val stored = db.songPlaylistMapTable.mappingsByPosition(playlistId)
        assertEquals(listOf(0, 1), stored.map { it.position })
        assertEquals(
            mapOf("first" to "first-occurrence", "second" to "second-occurrence"),
            stored.associate { it.songId to it.setVideoId },
        )
    }
}
