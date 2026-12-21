package app.n_zik.android.feature.library.artists.menu

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.models.Artist
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ArtistMenuFavoriteTest {
    private lateinit var database: DatabaseInitializer

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java).build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns database
    }

    @After fun tearDown() {
        unmockkObject(DatabaseInitializer.Companion)
        database.close()
    }

    @Test fun `two online taps using the same displayed artist report each committed rotation`() = runBlocking {
        val artist = Artist(id = "remote", name = "Artist")
        val changes = List(2) { async { changeArtistMenuFavorite(artist, allowDislike = true, insertIfMissing = true) } }
            .awaitAll()

        assertEquals(setOf(null to true, true to false), changes.toSet())
        assertEquals(false, database.artistTable.likeState(artist.id).first())
    }

    @Test fun `local toggle honors the stored state and leaves a removed artist absent`() = runBlocking {
        val display = Artist(id = "local", name = "Artist")
        assertNull(changeArtistMenuFavorite(display, allowDislike = false, insertIfMissing = false))
        assertNull(database.artistTable.findByIdDirect(display.id))
        database.artistTable.insertIgnore(display.copy(bookmarkedAt = 1L))

        assertEquals(true to null, changeArtistMenuFavorite(display, allowDislike = false, insertIfMissing = false))
        assertNull(database.artistTable.likeState(display.id).first())
    }
}
