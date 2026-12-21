package app.n_zik.android.feature.search.dialog

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistBrowseIdDialog
import app.n_zik.android.feature.library.playlists.dialog.ChangePlaylistBrowseIdDialog
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class SearchMetadataDisplayNamesTest {
    @get:Rule val compose = createComposeRule()
    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    private fun show(content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, content = content)
        }
        compose.mainClock.advanceTimeBy(400)
    }

    @Test
    fun `failed match rows hide title and author markers while retaining source song`() {
        val song = Song("id", "modified:e:Title: live", "modified:Artist", "3:00", null)
        show { MatchResultsDialog(0, 1, failedSongs = listOf(song), onDismiss = {}) }

        compose.onNodeWithText("Title: live - Artist").assertIsDisplayed()
        compose.onNodeWithText("modified:", substring = true).assertDoesNotExist()
        assertEquals("modified:e:Title: live", song.title)
        assertEquals("modified:Artist", song.artistsText)
    }

    @Test
    fun `artist browse search prefill hides the internal name marker`() {
        val artist = Artist("artist-id", name = "modified:Artist: collective")
        show {
            val dialog = ChangeArtistBrowseIdDialog { artist }
            LaunchedEffect(Unit) { dialog.onShortClick() }
            if (dialog.isActive) dialog.DialogBody()
        }
        compose.onNodeWithText("Artist: collective").assertIsDisplayed()
        compose.onNodeWithText("modified:", substring = true).assertDoesNotExist()
        assertEquals("modified:Artist: collective", artist.name)
    }

    @Test
    fun `album browse search prefill hides the internal title marker`() {
        val album = Album("album-id", title = "modified:Album: live")
        show {
            val dialog = ChangeAlbumBrowseIdDialog { album }
            LaunchedEffect(Unit) { dialog.onShortClick() }
            if (dialog.isActive) dialog.DialogBody()
        }
        compose.onNodeWithText("Album: live").assertIsDisplayed()
        compose.onNodeWithText("modified:", substring = true).assertDoesNotExist()
        assertEquals("modified:Album: live", album.title)
    }

    @Test
    fun `playlist browse search prefill hides stacked internal markers`() {
        val playlist = Playlist(1, "pinned:modified:Playlist: live")
        val context = ApplicationProvider.getApplicationContext<Application>()
        val owner = ProfileStorageIdentity("profile", "generation")
        mockkStatic(::appContext)
        mockkObject(ProfileWorkOwner)
        try {
            every { appContext() } returns context
            every { ProfileWorkOwner.capture(context) } returns owner
            every { ProfileWorkOwner.isBound(context, owner) } returns true
            show {
                val dialog = ChangePlaylistBrowseIdDialog { playlist }
                LaunchedEffect(Unit) { dialog.onShortClick() }
                if (dialog.isActive) dialog.DialogBody()
            }
            compose.onNodeWithText("Playlist: live").assertIsDisplayed()
            compose.onNodeWithText("modified:", substring = true).assertDoesNotExist()
            assertEquals("pinned:modified:Playlist: live", playlist.name)
        } finally {
            unmockkObject(ProfileWorkOwner)
            unmockkStatic(::appContext)
        }
    }
}
