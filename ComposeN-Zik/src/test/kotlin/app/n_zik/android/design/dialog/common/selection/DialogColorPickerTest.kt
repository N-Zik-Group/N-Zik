package app.n_zik.android.design.dialog.common.selection

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.R
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w480dp-h920dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DialogColorPickerTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun `color controls can be adjusted without touch coordinates`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape, uiRoundnessShape = CircleShape, artistThumbnailShape = CircleShape,
        )
        var applied = Color.Unspecified
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                DialogColorPicker(onDismiss = {}, initialColor = Color.Red, onColorSelected = { applied = it })
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_color_picker_hue))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(120f) }
        val panel = composeRule.onNodeWithContentDescription(context.getString(R.string.common_color_picker_sat_val))
        val dim = panel.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            .single { it.label == context.getString(R.string.common_color_picker_decrease_brightness) }
        composeRule.runOnIdle { assertTrue(dim.action()) }
        composeRule.onNodeWithText(context.getString(R.string.common_action_apply)).performClick()
        composeRule.runOnIdle {
            assertTrue(applied.green in .9f..<1f)
            assertTrue(applied.red < .01f && applied.blue < .01f)
        }
    }
}
