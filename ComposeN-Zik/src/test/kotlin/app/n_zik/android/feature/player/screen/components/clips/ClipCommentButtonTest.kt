package app.n_zik.android.feature.player.screen.components.clips

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ClipCommentButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `load replies follows the live accent and keeps the disabled text button color`() {
        val label = ApplicationProvider.getApplicationContext<Application>().getString(R.string.clip_comments_replies)
        val accent = mutableStateOf(Color.Yellow)
        val enabled = mutableStateOf(true)
        var disabledColor = Color.Unspecified
        compose.setContent {
            val palette = DefaultDarkColorPalette.copy(accent = accent.value)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(palette, Typography.fallback, CircleShape, CircleShape, CircleShape),
                LocalGlassPreviewSettings provides GlassSettings(enabled = false),
            ) {
                disabledColor = ButtonDefaults.textButtonColors().disabledContentColor
                ClipCommentButton(label, onClick = {}, enabled = enabled.value)
            }
        }
        fun labelColor(): Color {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single().layoutInput.style.color
        }
        assertEquals(Color.Yellow, labelColor())
        compose.runOnIdle { accent.value = Color.Cyan }
        assertEquals(Color.Cyan, labelColor())
        compose.runOnIdle { enabled.value = false }
        compose.onNodeWithText(label).assertIsNotEnabled()
        assertEquals(disabledColor, labelColor())
    }
}
