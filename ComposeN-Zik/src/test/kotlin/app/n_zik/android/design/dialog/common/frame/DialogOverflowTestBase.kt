package app.n_zik.android.design.dialog.common.frame

import android.content.Context
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule

import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

internal abstract class DialogOverflowTestBase {
    @get:Rule
    val composeRule = createComposeRule()

    protected val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    protected val app: Context = ApplicationProvider.getApplicationContext()

    protected fun content(block: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                block()
            }
        }
    }

    // This resolved ui-unit build's DpRect exposes only left/top/right/bottom, so derive
    // width/height explicitly (the landscape width test uses the same idiom).
    protected fun widthOf(bounds: DpRect): Dp = bounds.right - bounds.left
    protected fun heightOf(bounds: DpRect): Dp = bounds.bottom - bounds.top

    // A wrapped second line adds far more than this; a height spread within it ⇒ single line.
    protected val singleLineTolerance = 10.dp
}
