package app.n_zik.android.design.dialog.common.frame

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.design.dialog.common.progress.InProgressDialog
import app.n_zik.android.design.dialog.common.progress.SyncResultDialog
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w640dp-h360dp-land")
class DialogScrollableBodyTest {
    @get:Rule val composeRule = createComposeRule()
    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape, uiRoundnessShape = CircleShape, artistThumbnailShape = CircleShape,
    )

    @Test fun `long sync results scroll to the final item while footer remains visible`() {
        val dialog = SyncResultDialog(mutableStateOf(true), List(50) { "Result $it" to true }, 1)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) { dialog.Render() }
        }
        composeRule.mainClock.advanceTimeBy(300)
        val footerBefore = composeRule.onNodeWithTag("dialogFrameFooter").getBoundsInRoot()
        composeRule.onNodeWithText("✓ Result 49").performScrollTo().assertIsDisplayed()
        val footerAfter = composeRule.onNodeWithTag("dialogFrameFooter").assertIsDisplayed().getBoundsInRoot()
        assertEquals(footerBefore.top.value, footerAfter.top.value, 1f)
        val body = composeRule.onNodeWithTag("dialogFrameBody").getBoundsInRoot()
        val footer = composeRule.onNodeWithTag("dialogFrameFooter").getBoundsInRoot()
        assertEquals(body.bottom.value, footer.top.value, 1f)
    }

    @Test fun `default dialog scroll viewport meets both neighboring sections and retains fixed footer`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                DefaultDialog(onDismiss = {}, title = "Details", footer = {
                    ButtonRow(listOf(DialogButton("Close", onClick = {})))
                }) {
                    repeat(50) { BasicText("Detail $it") }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(300)
        val viewport = composeRule.onNode(hasScrollAction()).getBoundsInRoot()
        val header = composeRule.onNodeWithTag("dialogFrameHeader").getBoundsInRoot()
        val footer = composeRule.onNodeWithTag("dialogFrameFooter").getBoundsInRoot()
        assertEquals(header.bottom.value, viewport.top.value, 1f)
        assertEquals(footer.top.value, viewport.bottom.value, 1f)
        val first = composeRule.onNodeWithText("Detail 0").getBoundsInRoot()
        assertEquals(24f, first.top.value - viewport.top.value, 1f)
        composeRule.onNodeWithText("Detail 49").performScrollTo().assertIsDisplayed()
        assertEquals(footer.top.value,
            composeRule.onNodeWithTag("dialogFrameFooter").getBoundsInRoot().top.value, 1f)
        composeRule.onNodeWithText("Close").assertIsDisplayed()
    }

    @Test fun `matching progress separates short heading from instructions`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                InProgressDialog(total = 10, done = 2, text = "Matching songs", message = "Keep the app open while songs are matched.")
            }
        }
        composeRule.mainClock.advanceTimeBy(300)
        val header = composeRule.onNodeWithTag("dialogFrameHeader").getBoundsInRoot()
        val heading = composeRule.onNodeWithText("Matching songs").assertIsDisplayed().getBoundsInRoot()
        val message = composeRule.onNodeWithText("Keep the app open while songs are matched.").getBoundsInRoot()
        assertTrue(heading.top >= header.top && heading.bottom <= header.bottom)
        assertTrue(message.top >= header.bottom)
    }
}
