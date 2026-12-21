package app.n_zik.android.feature.library.playlists.dialog

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.PlaylistTable
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import android.os.Looper
import org.robolectric.Shadows.shadowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RenamePlaylistDisplayNameTest {
    @get:Rule val compose = createComposeRule()

    @After fun cleanup() = unmockkAll()

    @Test
    fun `rename input hides markers while unchanged and renamed saves preserve stored flags and identity`() {
        val rawName = "pinned:monthly:account:modified:Playlist: live"
        val application = ApplicationProvider.getApplicationContext<Application>()
        val resources = application.resources
        mockkStatic(::appContext, ::appTextResources)
        every { appContext() } returns application
        every { appTextResources() } returns resources
        val playlist = mutableStateOf(Playlist(42, rawName, browseId = "browse-id", isYoutubePlaylist = true))
        val table = mockk<PlaylistTable>()
        mockkObject(Database)
        every { Database.playlistTable } returns table
        coEvery { Database.awaitWriteBatch<Unit>(any(), any()) } coAnswers { secondArg<suspend Database.() -> Unit>().invoke(Database) }
        coEvery { Database.transaction(any()) } coAnswers { firstArg<suspend Database.() -> Unit>().invoke(Database) }
        coEvery { table.rename(42L, any()) } coAnswers {
            playlist.value = playlist.value.copy(name = secondArg())
            1
        }
        lateinit var dialog: RenamePlaylistDialog
        compose.setContent {
            val current = playlist.value
            dialog = RenamePlaylistDialog { current }
        }

        compose.runOnIdle {
            dialog.showDialog()
            assertEquals("Playlist: live", dialog.value.text)
            assertEquals(rawName, playlist.value.name)
            for (name in listOf("pinned:", "modified:Title", "monthly:", "account:", "e:", "local:pinned:Title")) {
                dialog.onSet(name)
                assertEquals(resources.getString(R.string.playlist_name_reserved_prefix), dialog.errorMessage)
                assertTrue(dialog.isActive)
                assertEquals(rawName, playlist.value.name)
            }
            dialog.onSet("rewind-yearly:2026")
            assertEquals(resources.getString(R.string.playlist_name_reserved), dialog.errorMessage)
            assertEquals(rawName, playlist.value.name)
            dialog.onSet(dialog.value.text)
            assertEquals(rawName, playlist.value.name)
        }
        compose.waitUntil(5_000) { shadowOf(Looper.getMainLooper()).idle(); !dialog.isActive }
        compose.runOnIdle {
            dialog.showDialog()
            dialog.onSet("New: playlist")
        }
        compose.waitUntil(5_000) { shadowOf(Looper.getMainLooper()).idle(); !dialog.isActive }
        compose.runOnIdle {
            assertEquals("pinned:monthly:account:modified:New: playlist", playlist.value.name)
            assertEquals(42L, playlist.value.id)
            assertEquals("browse-id", playlist.value.browseId)
            assertEquals(true, playlist.value.isYoutubePlaylist)
            dialog.showDialog()
            assertEquals("New: playlist", dialog.value.text)
        }
    }
}
