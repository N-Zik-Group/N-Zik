package app.n_zik.android.design.glass.controls

import android.app.Application
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.design.styling.DefaultLightColorPalette
import app.n_zik.android.design.styling.PureBlackColorPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class InputPaletteTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `changing palette retints selection and labels without replacing error and disabled roles`() {
        val palette = mutableStateOf(PureBlackColorPalette)
        val rendered = mutableListOf<Color>()
        compose.setContent {
            val current = palette.value
            val base = TextFieldDefaults.colors()
            val colors = base.withInputPalette(current)
            assertEquals(current.text, colors.unfocusedTextColor)
            assertEquals(current.textSecondary, colors.focusedPlaceholderColor)
            assertEquals(current.accent, colors.cursorColor)
            assertEquals(current.accent, colors.focusedLabelColor)
            assertEquals(current.accent, colors.textSelectionColors.handleColor)
            assertEquals(current.accent.copy(alpha = 0.35f), colors.textSelectionColors.backgroundColor)
            assertEquals(base.errorCursorColor, colors.errorCursorColor)
            assertEquals(base.disabledTextColor, colors.disabledTextColor)
            SideEffect { rendered.add(colors.cursorColor) }
        }
        compose.runOnIdle { palette.value = DefaultLightColorPalette }
        compose.runOnIdle {
            assertEquals(PureBlackColorPalette.accent, rendered.first())
            assertEquals(DefaultLightColorPalette.accent, rendered.last())
        }
    }
}
