package app.n_zik.android.feature.library.playlists.local.screen.actions

import java.util.concurrent.atomic.AtomicBoolean
import android.app.Application
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.playlists.components.PlaylistRemovalResult
import app.n_zik.android.feature.library.playlists.components.removeStoredPlaylistSongs
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.feature.library.playlists.local.screen.tracks.localPlaylistActionSongs
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.core.coroutines.NzikDispatchers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class LocalPlaylistDeletionActionTest {
    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val playlist = Playlist(id = 1, name = "Test playlist")
    private val first = Song.makePlaceholder("first")
    private val second = Song.makePlaceholder("second")
    private val recommended = Song.makePlaceholder("recommended")
    private val owner = ProfileStorageIdentity("profile", "generation")
    private val membershipEditable = mutableStateOf(true)
    private val dataScheduler = TestCoroutineScheduler()
    private lateinit var selector: ItemSelector<Song>
    private lateinit var delete: MenuIcon

    @Test
    fun `the delete menu freezes stored ids and keeps a replacement selection`() = withRemovalMocks {
        val completed = AtomicBoolean(false)
        val success = context.getString(
            R.string.playlist_remove_songs_success_format,
            context.getString(R.string.common_delete_success),
            2,
        )
        every { Toaster.s(success, Toast.LENGTH_SHORT) } answers { completed.set(true) }
        coEvery { removeStoredPlaylistSongs(playlist, listOf(second.id, first.id), owner) } returns
            PlaylistRemovalResult(removed = 2, failed = 0)
        mountAction()

        compose.runOnIdle {
            selector.isActive = true
            selector.add(recommended)
            assertFalse(delete.isEnabled)
            delete.onShortClick()
        }
        confirmation(1).assertDoesNotExist()

        compose.runOnIdle {
            selector.add(first)
            assertTrue(delete.isEnabled)
            delete.onShortClick()
            selector.add(second)
        }
        confirmation(1).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        dataScheduler.runCurrent()
        confirmation(1).assertDoesNotExist()
        coVerify(exactly = 0) { removeStoredPlaylistSongs(any(), any(), any()) }

        compose.runOnIdle {
            assertEquals(listOf(recommended, first, second), selector.toList())
            selector.remove(first)
            selector.add(first)
            delete.onShortClick()
            selector.toggle(second, Song::id)
        }
        confirmation(2).assertIsDisplayed()
        confirmRemoval()
        awaitMainCondition { completed.get() }
        coVerify(exactly = 1) { removeStoredPlaylistSongs(playlist, listOf(second.id, first.id), owner) }
        compose.runOnIdle {
            assertTrue(selector.isActive)
            assertEquals(listOf(recommended, first), selector.toList())
        }
    }

    @Test
    fun `confirmation uses the current owner and membership permission`() = withRemovalMocks {
        mountAction()
        compose.runOnIdle {
            selector.isActive = true
            selector.add(first)
            delete.onShortClick()
            membershipEditable.value = false
        }
        confirmRemoval()
        confirmation(1).assertDoesNotExist()

        compose.runOnIdle {
            membershipEditable.value = true
            delete.onShortClick()
            every { ProfileWorkOwner.isBound(any(), owner) } returns false
        }
        confirmRemoval()
        confirmation(1).assertDoesNotExist()
        coVerify(exactly = 0) { removeStoredPlaylistSongs(any(), any(), any()) }
    }

    @Test
    fun `removal completion leaves the selection when the owner changes during removal`() = withRemovalMocks {
        val stillBound = AtomicBoolean(true)
        val checkedAfterRemoval = AtomicBoolean(false)
        every { ProfileWorkOwner.isBound(any(), owner) } answers {
            val bound = stillBound.get()
            if (!bound) {
                assertEquals(Looper.getMainLooper(), Looper.myLooper())
                checkedAfterRemoval.set(true)
            }
            bound
        }
        every { Toaster.s(any<String>(), any()) } just Runs
        coEvery { removeStoredPlaylistSongs(playlist, listOf(first.id), owner) } coAnswers {
            stillBound.set(false)
            PlaylistRemovalResult(removed = 1, failed = 0)
        }

        mountAction()
        compose.runOnIdle {
            selector.isActive = true
            selector.add(first)
            delete.onShortClick()
        }
        confirmRemoval()
        awaitMainCondition { checkedAfterRemoval.get() }

        coVerify(exactly = 1) { removeStoredPlaylistSongs(playlist, listOf(first.id), owner) }
        verify(exactly = 2) { ProfileWorkOwner.isBound(any(), owner) }
        verify(exactly = 0) { Toaster.s(any<String>(), any()) }
        compose.runOnIdle {
            assertTrue(selector.isActive)
            assertEquals(listOf(first), selector.toList())
        }
    }

    private fun mountAction() {
        val menu = MenuState()
        val navController = NavController(context)
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape,
            uiRoundnessShape = CircleShape,
            artistThumbnailShape = CircleShape,
        )
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, LocalMenuState provides menu) {
                val current = ItemSelector<Song>()
                val action = LocalPlaylistDeletionAction(
                    playlistId = playlist.id,
                    playlist = playlist,
                    storedSongs = listOf(first, second),
                    actionSongs = {
                        localPlaylistActionSongs(
                            listOf(first, second, recommended),
                            current,
                            onDeviceOnly = false,
                            selectionActive = current.isActive,
                        )
                    },
                    itemSelector = current,
                    membershipEditable = membershipEditable,
                    menuState = menu,
                    coroutineScope = rememberCoroutineScope(),
                    navController = navController,
                )
                SideEffect {
                    selector = current
                    delete = action.toolbarAction()
                }
                action.Render()
            }
        }
    }

    private fun confirmation(count: Int) =
        compose.onNodeWithText(context.getString(R.string.playlist_remove_songs_confirmation, count))

    private fun confirmRemoval() {
        compose.onNodeWithText(context.getString(R.string.common_action_remove)).performClick()
        dataScheduler.runCurrent()
    }

    private fun awaitMainCondition(condition: () -> Boolean) {
        val mainLooper = shadowOf(Looper.getMainLooper())
        compose.waitUntil(5_000) {
            mainLooper.idle()
            condition()
        }
    }

    private fun withRemovalMocks(test: () -> Unit) {
        mockkObject(ProfileWorkOwner, Toaster, NzikDispatchers)
        mockkStatic(::removeStoredPlaylistSongs)
        every { ProfileWorkOwner.capture(any()) } returns owner
        every { ProfileWorkOwner.isBound(any(), owner) } returns true
        every { NzikDispatchers.DATA } returns StandardTestDispatcher(dataScheduler)
        try {
            test()
        } finally {
            unmockkStatic(::removeStoredPlaylistSongs)
            unmockkObject(ProfileWorkOwner, Toaster, NzikDispatchers)
        }
    }
}
