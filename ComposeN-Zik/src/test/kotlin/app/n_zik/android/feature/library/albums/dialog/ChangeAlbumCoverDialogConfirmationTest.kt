package app.n_zik.android.feature.library.albums.dialog

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.design.image.PickedImageEditor
import app.n_zik.android.design.image.PreparedImage
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongAlbumMap
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.database.DatabaseInitializer
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.every
import io.mockk.just
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ChangeAlbumCoverDialogConfirmationTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var db: DatabaseInitializer

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries()
            .build()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        mockkObject(DatabaseInitializer.Companion, ImageCacheFactory, PickedImageEditor, Toaster)
        every { DatabaseInitializer.Instance } returns db
        every { ImageCacheFactory.clearCacheForKey(any(), any(), any()) } just Runs
        every { Toaster.done() } just Runs
    }

    @After
    fun cleanup() {
        unmockkObject(DatabaseInitializer.Companion, ImageCacheFactory, PickedImageEditor, Toaster)
        unmockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        db.close()
    }

    // The test waits for Room writes before checking the persisted artwork.
    @Test
    fun `album details confirmation changes the album cover and preserves track artwork`() = runBlocking<Unit> {
        val album = Album("album-1", thumbnailUrl = "https://example.com/album.jpg")
        val trackCover = "${MODIFIED_PREFIX}https://example.com/custom-track.jpg"
        val track = Song.makePlaceholder("song-1").copy(thumbnailUrl = trackCover)
        val replacement = "https://example.com/replacement.jpg"
        coEvery { PickedImageEditor.prepareSource(any(), Uri.parse(replacement)) } returns mockk<PreparedImage>(relaxed = true)
        db.albumTable.insertIgnore(album)
        db.songTable.upsert(track)
        db.songAlbumMapTable.upsert(listOf(SongAlbumMap(track.id, album.id, position = 0)))

        lateinit var dialog: ChangeAlbumCoverDialog
        compose.setContent {
            dialog = ChangeAlbumCoverDialog.forAlbumDetails { album }
        }
        compose.runOnIdle {
            dialog.showDialog()
            dialog.onSet(replacement)
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            !dialog.isActive
        }

        assertEquals("$MODIFIED_PREFIX$replacement", db.albumTable.findByIdDirect(album.id)?.thumbnailUrl)
        assertEquals(trackCover, db.songTable.findByIdDirect(track.id)?.thumbnailUrl)
    }
}
