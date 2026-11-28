package app.n_zik.android.components.dialog.common

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.enums.FontType
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class TextInputDialogValidationTest {
    @get:Rule val composeRule = createComposeRule()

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
