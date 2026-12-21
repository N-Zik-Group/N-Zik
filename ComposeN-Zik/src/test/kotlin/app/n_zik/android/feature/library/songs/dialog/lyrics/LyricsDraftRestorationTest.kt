package app.n_zik.android.feature.library.songs.dialog.lyrics

import java.io.File
import android.app.Application
import android.content.Context
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.LyricsTable
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.setActiveProfile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LyricsDraftRestorationTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val song = mutableStateOf("song")
    private lateinit var dialog: EditLyricsDialog
    private lateinit var restoration: StateRestorationTester
    private lateinit var savedState: SaveableStateRegistry

    @After fun cleanup() = unmockkAll()

    private fun openAndEdit() {
        val app = context
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns app
        Dependencies.init(application)
        restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalAppearance provides Appearance(
                ColorPalette.fallback, Typography.fallback, CircleShape, CircleShape, CircleShape,
            )) {
                PlayerLyricsDialogHost {
                    savedState = requireNotNull(LocalSaveableStateRegistry.current)
                    val id = song.value
                    dialog = EditLyricsDialog(id, LyricsType.Unsynced, {
                        EditLyricsDialog.editedLyrics(id, LyricsType.Unsynced, "Saved lyrics")
                    }, {}, title = "Title for $id")
                    dialog.Render()
                }
            }
        }
        compose.runOnIdle { dialog.showDialog() }
        compose.onNodeWithText("Saved lyrics").performTextReplacement("My unsaved lyrics")
        compose.onNodeWithText("My unsaved lyrics").assertIsDisplayed()
    }

    @Test
    fun openDraftSurvivesRestorationAndCancelledDraftStaysClosed() {
        openAndEdit()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Title for song").assertIsDisplayed()
        compose.onNodeWithText("My unsaved lyrics").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.theme_store_draft_resume)).performClick()
        compose.onNodeWithText("My unsaved lyrics").assertIsDisplayed()

        compose.runOnIdle { dialog.hideDialog() }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle { assertFalse(dialog.isActive) }
        compose.runOnIdle { dialog.showDialog() }
        compose.onNodeWithText("Saved lyrics").assertIsDisplayed()
    }

    @Test
    fun discardDeletesOnlyTheOriginalSongDraft() {
        openAndEdit()
        compose.runOnIdle { song.value = "another" }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(context.getString(R.string.theme_store_draft_resume)).assertDoesNotExist()
        compose.runOnIdle { song.value = "song" }
        compose.onNodeWithText(context.getString(R.string.theme_store_draft_discard)).performClick()
        compose.runOnIdle { dialog.showDialog() }
        compose.onNodeWithText("Saved lyrics").assertIsDisplayed()
    }

    @Test
    fun differentProfileCannotRestoreTheDraft() {
        openAndEdit()
        val original = getActiveProfile(context)
        val store = LyricsEditorDrafts(context, requireNotNull(ProfileWorkOwner.capture(context)), "song")
        try {
            restoration.emulateSavedInstanceStateRestore()
            assertEquals("My unsaved lyrics", store.load()?.text)
            compose.runOnIdle { setActiveProfile("other", context) }
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText(context.getString(R.string.theme_store_draft_resume)).assertDoesNotExist()
            compose.onNodeWithText("My unsaved lyrics").assertDoesNotExist()
        } finally {
            setActiveProfile(original, context)
            store.clear()
        }
    }

    @Test
    fun largeTextStaysOutsideTheRecreationBundle() {
        openAndEdit()
        val marker = "unique draft marker"
        val largeText = marker + "la ".repeat(110_000)
        compose.runOnIdle {
            dialog.value = TextFieldValue(largeText)
            assertFalse(savedState.performSave().toString().contains(marker))
            val owner = requireNotNull(ProfileWorkOwner.capture(context))
            val name = LyricsEditorDrafts.preferencesName(owner.id)
            // Wait for apply(), then open a separate copy with a fresh Android preferences reader.
            assertTrue(context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().commit())
            val coldOwner = owner.copy(id = "coldread")
            val coldName = LyricsEditorDrafts.preferencesName(coldOwner.id)
            val directory = File(context.applicationInfo.dataDir, "shared_prefs")
            directory.resolve("$name.xml").copyTo(directory.resolve("$coldName.xml"), overwrite = true)
            try {
                assertEquals(largeText, LyricsEditorDrafts(context, coldOwner, "song").load()?.text)
            } finally {
                context.deleteSharedPreferences(coldName)
            }
            dialog.hideDialog()
        }
    }

    @Test
    fun savingRestoredDraftRemovesTheOffer() {
        val table = mockk<LyricsTable>(relaxed = true)
        mockkObject(Database)
        every { Database.lyricsTable } returns table
        coEvery { Database.awaitWriteBatch<Unit>(any(), any()) } coAnswers {
            secondArg<suspend Database.() -> Unit>().invoke(Database)
        }
        coEvery { Database.transaction(any()) } coAnswers { firstArg<suspend Database.() -> Unit>().invoke(Database) }
        openAndEdit()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(context.getString(R.string.theme_store_draft_resume)).performClick()
        compose.onNodeWithText(context.getString(R.string.common_action_save)).performClick()
        compose.waitUntil(5_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            !dialog.isActive
        }
        assertNull(LyricsEditorDrafts(context, requireNotNull(ProfileWorkOwner.capture(context)), "song").load())
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(context.getString(R.string.theme_store_draft_resume)).assertDoesNotExist()
    }
}
