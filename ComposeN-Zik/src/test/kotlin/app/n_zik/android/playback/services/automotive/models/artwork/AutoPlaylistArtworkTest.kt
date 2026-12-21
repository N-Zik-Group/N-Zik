package app.n_zik.android.playback.services.automotive.models.artwork

import java.io.File
import kotlin.math.abs

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.ParcelFileDescriptor
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.feature.settings.dialog.home.buildSectionDefs
import app.n_zik.android.feature.home.screen.auto.AutoHomeRail
import app.n_zik.android.feature.home.screen.auto.autoHomeShelves
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongPlaylistMapTable
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ownedPlaylistThumbnail
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.automotive.browse.home.autoHomeGrid
import app.n_zik.android.integration.widgets.home.widgetPlaylistCover

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AutoPlaylistArtworkTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val table = mockk<SongPlaylistMapTable>()
    private val files = mutableListOf<File>()

    @Before fun setup() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns app
        mockkObject(Database, NetworkQualityHelper)
        every { Database.songPlaylistMapTable } returns table
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
    }

    @After fun cleanup() {
        unmockkAll()
        files.forEach { it.delete() }
        app.preferences.edit().clear().commit()
    }

    private fun paint(file: File, color: Int): File {
        files.add(file)
        file.parentFile?.mkdirs()
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(color)
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    // Bridge the suspending browse API to JUnit 4.
    @Test fun rewindHomeExposesFourOrderedCoversOnlyToTrustedReaders() = runBlocking {
        mockkStatic(::autoHomeShelves)
        val card = HomeShortcut("rewindPlaylist", "7", "December")
        coEvery { autoHomeShelves(any()) } returns mapOf("rewind" to listOf(AutoHomeRail("Rewind", listOf(card))))
        app.preferences.edit().apply {
            buildSectionDefs().forEach { (id, def) -> putBoolean(def.preferenceKey, id == "rewind") }
        }.commit()
        val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        val songs = colors.mapIndexed { index, color ->
            val file = paint(File.createTempFile("auto-cover", ".png", app.cacheDir), color)
            Song.makePlaceholder("track-$index").copy(
                title = "Song $index", artistsText = "Artist", thumbnailUrl = file.toURI().toString(),
            )
        }
        every { table.coverThumbnailSongs(7L) } returns flowOf(songs)
        val uri = requireNotNull(autoHomeGrid(app, emptyList()).single().mediaMetadata.artworkUri)
        assertTrue(AutoPlaylistArtwork.handles(uri))
        assertEquals(uri, AutoPlaylistArtwork.uri(app, Database, 7L))
        val widget = requireNotNull(widgetPlaylistCover(app, getActiveProfile(app), card))
        val provider = spyk(ArtworkContentProvider().also { it.attachInfo(app, null) })
        every { provider.callingPackage } returns "untrusted.reader"
        assertNull(provider.openFile(uri, "r"))
        every { provider.callingPackage } returns app.packageName
        val descriptor = requireNotNull(provider.openFile(uri, "r"))
        val bitmap = ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { requireNotNull(BitmapFactory.decodeStream(it)) }
        try {
            colors.forEachIndexed { index, expected ->
                val x = bitmap.width * (1 + 2 * (index % 2)) / 4
                val y = bitmap.height * (1 + 2 * (index / 2)) / 4
                val pixel = bitmap.getPixel(x, y)
                val widgetPixel = widget.getPixel(x * widget.width / bitmap.width, y * widget.height / bitmap.height)
                assertTrue(abs(Color.red(expected) - Color.red(widgetPixel)) < 20)
                assertTrue(abs(Color.green(expected) - Color.green(widgetPixel)) < 20)
                assertTrue(abs(Color.blue(expected) - Color.blue(widgetPixel)) < 20)
                assertTrue(abs(Color.red(expected) - Color.red(pixel)) < 20)
                assertTrue(abs(Color.green(expected) - Color.green(pixel)) < 20)
                assertTrue(abs(Color.blue(expected) - Color.blue(pixel)) < 20)
            }
        } finally {
            bitmap.recycle()
            widget.recycle()
        }
    }

    // Bridge the suspending artwork lookup to JUnit 4.
    @Test fun customPlaylistArtworkTakesPrecedenceOverSongCovers() = runBlocking {
        val profile = getActiveProfile(app)
        val file = paint(ownedPlaylistThumbnail(app, profile, "playlist_7"), Color.RED)
        val uri = requireNotNull(AutoPlaylistArtwork.uri(app, Database, 7L))
        assertEquals(file, ArtworkContentProvider.registeredSourceFile(app, profile, uri))
        verify(exactly = 0) { table.coverThumbnailSongs(7L) }
    }
}
