package app.n_zik.android.feature.library.songs.dialog.update

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.models.Song
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class UpdateSongDialogConfirmationTest {
    @get:Rule val compose = createComposeRule()
    private val selection = slot<SongUpdateSelection>()
    private val song = Song("abcdefghijk", "modified:Custom", "modified:Artist", "3:00", "modified:cover")
    private val appearance = Appearance(
        DefaultDarkColorPalette, typographyOf(Color.White, true, false, FontType.Rubik),
        CircleShape, CircleShape, CircleShape,
    )

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        mockkStatic("app.n_zik.android.data.profiles.preferences.ProfilePreferencesKt")
        every { getActiveProfile(any()) } returns "active"
        mockkStatic("app.n_zik.android.feature.library.songs.dialog.update.SongUpdateOperationsKt")
        coEvery { runSongUpdate(any(), any(), capture(selection), any()) } returns Unit
        mockkObject(NzikDispatchers)
        every { NzikDispatchers.fireAndForget(any<kotlinx.coroutines.CoroutineDispatcher>()) } returns
            CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
    }

    @After
    fun teardown() {
        unmockkAll()
    }

    @Test
    fun `same song database emissions retain active checkboxes and Apply receives latest row`() {
        val currentSong = mutableStateOf(song)
        lateinit var dialog: UpdateSongDialog
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                dialog = UpdateSongDialog(currentSong.value)
                Column { dialog.DialogBody(); dialog.Buttons() }
            }
        }
        val retained = dialog
        compose.runOnIdle { retained.showDialog() }
        click(R.string.metadata_action_refresh_title_from_youtube)
        val latest = song.copy(title = "Committed title", totalPlayTimeMs = 12_000L)
        compose.runOnIdle { currentSong.value = latest }
        compose.runOnIdle {
            assertSame(retained, dialog)
            assertTrue(dialog.isActive)
            assertTrue(dialog.items.single { it.id == "title" }.selected)
            assertEquals(latest, dialog.song.get())
        }
        click(R.string.common_action_apply)
        coVerify(exactly = 1) { runSongUpdate(any(), latest, any(), "active") }
        assertEquals(SongUpdateSelection(title = true), selection.captured)
    }

    @Test
    fun `real select all and Apply dispatch all reset options`() {
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val dialog = UpdateSongDialog(song)
                Column { dialog.DialogBody(); dialog.Buttons() }
            }
        }
        click(R.string.common_option_all)
        compose.waitForIdle()
        click(R.string.common_action_apply)
        assertEquals(SongUpdateSelection(true, true, true, true, true, true, true), selection.captured)
    }

    @Test
    fun `favorite reset starts unchecked and Apply dispatches only the explicit choice`() {
        lateinit var dialog: UpdateSongDialog
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                dialog = UpdateSongDialog(song)
                Column { dialog.DialogBody(); dialog.Buttons() }
            }
        }
        compose.runOnIdle {
            assertTrue(dialog.items.none { it.selected })
        }
        click(R.string.song_like_status_action_reset)
        click(R.string.common_action_apply)
        assertEquals(SongUpdateSelection(favorite = true), selection.captured)
    }

    @Test
    fun `offline download removal is independent from playback cache`() {
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val dialog = UpdateSongDialog(song)
                Column { dialog.DialogBody(); dialog.Buttons() }
            }
        }
        click(R.string.song_update_action_remove_offline_download)
        click(R.string.common_action_apply)
        assertEquals(SongUpdateSelection(offlineDownload = true), selection.captured)
    }

    @Test
    fun `batch confirms the opening selection and keeps its dialog host during progress`() {
        val initial = listOf(song)
        val shownSongs = mutableStateOf(initial)
        val replacement = Song("zyxwvutsrqp", "Later track", null, "3:00", null)
        val finishing = CompletableDeferred<Unit>()
        val confirmed = slot<List<Song>>()
        val stop = slot<Deferred<Unit>>()
        coEvery { runSongUpdateBatch(any(), capture(confirmed), any(), "active", any(), capture(stop), any()) } coAnswers {
            finishing.await()
            1
        }
        lateinit var dialog: UpdateSongDialog
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val targets = shownSongs.value
                dialog = UpdateSongDialog { targets }
                dialog.Render()
            }
        }
        compose.runOnIdle { dialog.onShortClick() }
        click(R.string.song_like_status_action_reset)
        val titleId = compose.onNodeWithTag("dialogFrameTitle").fetchSemanticsNode().id
        compose.runOnIdle { shownSongs.value = listOf(replacement) }
        try {
            click(R.string.common_action_apply)
            compose.onNodeWithText("0 / 1").assertIsDisplayed()
            assertEquals(initial, confirmed.captured)
            assertEquals(titleId, compose.onNodeWithTag("dialogFrameTitle").fetchSemanticsNode().id)
            compose.runOnIdle {
                dialog.requestDismiss()
                assertTrue(dialog.isActive)
                assertTrue(!stop.captured.isCompleted)
            }
            click(R.string.common_action_cancel)
            compose.runOnIdle {
                assertTrue(stop.captured.isCompleted)
                assertTrue(dialog.isActive)
            }
        } finally {
            finishing.complete(Unit)
        }
    }

    private fun click(resource: Int) {
        compose.onNodeWithText(ApplicationProvider.getApplicationContext<Application>().getString(resource)).performClick()
    }
}
