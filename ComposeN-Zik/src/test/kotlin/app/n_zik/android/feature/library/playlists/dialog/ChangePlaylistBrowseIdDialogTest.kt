package app.n_zik.android.feature.library.playlists.dialog

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.models.Playlist
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.feature.library.playlists.actions.changeStoredPlaylistBrowseId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class ChangePlaylistBrowseIdDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `unlink rejects a replacement bookmark and waits for the original write`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val owner = ProfileStorageIdentity("profile", "generation")
        val playlist = Playlist(id = 1L, name = "Playlist", browseId = "VLPLexample")
        val observedPlaylist = mutableStateOf(playlist)
        val finishWrite = CompletableDeferred<Boolean>()
        lateinit var dialog: ChangePlaylistBrowseIdDialog
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape,
            uiRoundnessShape = CircleShape,
            artistThumbnailShape = CircleShape,
        )
        mockkStatic(::appContext, ::changeStoredPlaylistBrowseId)
        mockkObject(ProfileWorkOwner, Toaster)
        every { appContext() } returns context
        every { ProfileWorkOwner.capture(context) } returns owner
        every { ProfileWorkOwner.isBound(context, owner) } returns true
        coEvery { changeStoredPlaylistBrowseId(playlist.id, any(), owner, playlist, any()) } coAnswers { finishWrite.await() }
        justRun { Toaster.done() }
        justRun { Toaster.e(R.string.metadata_save_failed) }
        try {
            compose.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    dialog = ChangePlaylistBrowseIdDialog { observedPlaylist.value }
                    dialog.Render()
                }
            }
            compose.runOnIdle { dialog.onShortClick() }
            val unlink = context.getString(R.string.common_action_unlink)
            val mainLooper = shadowOf(Looper.getMainLooper())
            compose.runOnIdle { observedPlaylist.value = playlist.copy(id = 2L) }
            compose.onNodeWithText(unlink).performClick()
            compose.waitUntil(5_000) {
                mainLooper.idle()
                dialog.isEnabled
            }
            assertTrue(dialog.isActive)
            coVerify(exactly = 0) { changeStoredPlaylistBrowseId(any(), any(), any(), any(), any()) }

            compose.runOnIdle { observedPlaylist.value = playlist }
            compose.onNodeWithText(unlink).performClick()
            compose.onNodeWithText(context.getString(R.string.common_action_cancel)).assertIsNotEnabled()
            compose.runOnIdle {
                dialog.requestDismiss()
                assertTrue(dialog.isActive)
            }

            finishWrite.complete(true)
            compose.waitUntil(5_000) {
                mainLooper.idle()
                !dialog.isActive
            }
        } finally {
            finishWrite.complete(true)
            unmockkObject(ProfileWorkOwner, Toaster)
            unmockkStatic(::appContext, ::changeStoredPlaylistBrowseId)
        }
    }
}
