package app.n_zik.android.feature.library.albums.menu

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.models.Album
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
class SavedAlbumMenuFavoriteTest {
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

    @Test fun `rapid favorite taps report each committed state and preserve the cache hint`() = runTest {
        val album = Album(id = "local", lastFetch = 123L)
        database.albumTable.insertIgnore(album)
        val changes = List(2) { async { changeSavedAlbumFavorite(album.id, allowDislike = true) } }.awaitAll()

        assertEquals(setOf(AlbumMenuFavoriteChange(null, true, 123L), AlbumMenuFavoriteChange(true, false, null)), changes.toSet())
        assertEquals(false, database.albumTable.likeState(album.id).first())
    }

    @Test fun `removed album cannot produce a success and a saved favorite can return to neutral`() = runTest {
        val album = Album(id = "missing", bookmarkedAt = 1L)
        assertNull(changeSavedAlbumFavorite(album.id, allowDislike = false))
        database.albumTable.insertIgnore(album)
        assertNull(changeSavedAlbumFavorite(album.id, allowDislike = false) { it == null })
        assertEquals(true, database.albumTable.likeState(album.id).first())
        assertEquals(AlbumMenuFavoriteChange(true, null, null), changeSavedAlbumFavorite(album.id, allowDislike = false))
    }
}
