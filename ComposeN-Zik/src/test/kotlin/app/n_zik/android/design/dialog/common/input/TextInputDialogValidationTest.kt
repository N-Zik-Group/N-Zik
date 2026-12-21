package app.n_zik.android.design.dialog.common.input

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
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
import app.n_zik.android.design.dialog.common.selection.StringListDialog
import app.n_zik.android.feature.settings.dialog.shared.SettingsInputDialog
import app.n_zik.android.feature.settings.components.ai.CustomItemLimitDialog
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class TextInputDialogValidationTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun `duplicate folder stays editable and removal names the selected path`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val appearance = Appearance(DefaultDarkColorPalette, typographyOf(Color.White, true, false, FontType.Rubik),
            CircleShape, CircleShape, CircleShape)
        val blocked = mutableStateOf(listOf("/Music/old"))
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                StringListDialog("Blocked folders", "Add folder", "Path", "Remove this folder?", "Already blocked",
                    blocked.value, add = { blocked.value += it }, remove = { blocked.value -= it }, onDismiss = {})
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_action_delete)).performClick()
        composeRule.onNodeWithText("Remove this folder?\n\n/Music/old").assertExists()
        composeRule.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        composeRule.onNodeWithText("Add folder").performClick()
        val input = composeRule.onNode(hasSetTextAction())
        val save = composeRule.onNodeWithText(context.getString(R.string.common_action_save))
        input.performTextReplacement("/Music/old")
        save.performClick()
        composeRule.onNodeWithText("Already blocked").assertExists()
        input.performTextReplacement("/Music/new")
        save.performClick()
        composeRule.runOnIdle { assertEquals(listOf("/Music/old", "/Music/new"), blocked.value) }
    }

    @Test fun `cache size uses the same validator for Apply and keyboard Done`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val appearance = Appearance(DefaultDarkColorPalette, typographyOf(Color.White, true, false, FontType.Rubik),
            CircleShape, CircleShape, CircleShape)
        var saved: Int? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                InputNumericDialog({}, "Cache size", "20", 1..100, "Size", { saved = it })
            }
        }
        val apply = composeRule.onNodeWithText(context.getString(R.string.common_action_apply))
        val cancel = composeRule.onNodeWithText(context.getString(R.string.common_action_cancel))
        assertTrue(cancel.getBoundsInRoot().right <= apply.getBoundsInRoot().left)
        composeRule.onNodeWithText("---").assertDoesNotExist()
        val input = composeRule.onNode(hasSetTextAction())
        input.performTextReplacement("101")
        apply.performClick()
        val error = composeRule.onNodeWithText(context.getString(R.string.common_validation_maximum_value_format, 100))
        error.assertExists()
        input.performTextReplacement("1000")
        error.assertDoesNotExist()
        input.performImeAction()
        error.assertExists()
        composeRule.runOnIdle { assertNull(saved) }

        input.performTextReplacement("75")
        error.assertDoesNotExist()
        input.performImeAction()
        composeRule.runOnIdle { assertEquals(75, saved) }

        input.performTextReplacement("80")
        apply.performClick()
        composeRule.runOnIdle { assertEquals(80, saved) }
    }

    @Test fun `invalid custom item limit stays open and can be corrected`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape, uiRoundnessShape = CircleShape, artistThumbnailShape = CircleShape,
        )
        val open = mutableStateOf(true)
        var saved: Int? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                if (open.value) CustomItemLimitDialog(10, onDismiss = { open.value = false }, onSave = { saved = it })
            }
        }

        val input = composeRule.onNode(hasSetTextAction())
        val save = composeRule.onNodeWithText(context.getString(R.string.common_action_save))
        input.performTextReplacement("abc")
        save.performClick()
        composeRule.onNodeWithText(context.getString(R.string.common_validation_invalid_input)).assertExists()
        composeRule.runOnIdle { assertNull(saved) }

        input.performTextReplacement("42")
        input.performImeAction()
        input.assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(42, saved) }
    }

    @Test
    fun `a deferred name submission keeps its draft after rejection`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val appearance = Appearance(DefaultDarkColorPalette, typographyOf(Color.White, true, false, FontType.Rubik),
            CircleShape, CircleShape, CircleShape)
        val submitting = mutableStateOf(false)
        var dismissed = false
        var requestedName = ""
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                SettingsInputDialog(
                    title = "Profile name",
                    onDismiss = { dismissed = true },
                    dismissOnSubmit = false,
                    submitting = submitting.value,
                    onSetValue = {
                        requestedName = it
                        submitting.value = true
                    },
                ).Render()
            }
        }
        val input = composeRule.onNode(hasSetTextAction())
        input.performTextReplacement("Existing profile")
        input.performImeAction()
        composeRule.runOnIdle {
            assertEquals("Existing profile", requestedName)
            assertFalse(dismissed)
            submitting.value = false
        }
        input.assertTextEquals("Existing profile")
    }

    @Test
    fun `validation error is below the input inside the shared dialog`() {
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape, uiRoundnessShape = CircleShape, artistThumbnailShape = CircleShape,
        )
        val dialog = object : TextInputDialog(InputDialogConstraints.ALL) {
            override val dialogTitle: String
                @Composable get() = "Playlist name"
            override val keyboardOption = KeyboardOptions.Default
            override var value = TextFieldValue("")
            override var isActive = true
        }.apply { errorMessage = "Enter a playlist name" }
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) { dialog.Render() }
        }
        val input = composeRule.onNode(hasSetTextAction()).getBoundsInRoot()
        val error = composeRule.onNodeWithText("Enter a playlist name").getBoundsInRoot()
        assertTrue(error.top >= input.bottom)
    }

    @Test fun `rejected edit does not prevent saving the accepted value`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val dialog = object : TextInputDialog(InputDialogConstraints.ALL) {
            override val dialogTitle: String
                @Composable get() = ""
            override val keyboardOption = KeyboardOptions.Default
            override var value = TextFieldValue("Existing title")
            override var isActive = true
        }

        assertFalse(dialog.onValueChanged("Rejected\npaste"))
        assertTrue(dialog.errorMessage.isNotEmpty())

        dialog.onSet(dialog.value.text)
        assertTrue(dialog.errorMessage.isEmpty())

        dialog.onSet("   ")
        assertTrue(dialog.errorMessage.isNotEmpty())
    }
}
