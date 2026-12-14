package app.n_zik.android.components.ui.screens.rewind.slides

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.components.ui.screens.rewind.rewindShareCaptureActive

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class RewindAdaptiveTitleTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun adaptiveTitleKeepsItsTwoLineDesignWhenItFits() {
        val designText = "ab\ncd"
        val density = arrayOf(Density(1f, 1f))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            density[0] = LocalDensity.current
            val textScale = rememberRewindScale()
            Column(Modifier.width(320.dp)) {
                // Control: one line at the same scaled size.
                Text(
                    text = "ef",
                    color = Color.White,
                    fontSize = textScale.size(34.sp),
                    lineHeight = textScale.size(34.sp),
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    modifier = Modifier.testTag("oneLineControl")
                )
                RewindAdaptiveTitle(
                    text = designText,
                    color = Color.White,
                    fontSize = textScale.size(34.sp),
                    lineHeight = textScale.size(34.sp),
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.testTag("adaptiveTitle")
                )
            }
        }
        composeRule.waitForIdle()

        val adaptiveNode = composeRule.onNodeWithTag("adaptiveTitle").fetchSemanticsNode()
        val controlHeight = composeRule.onNodeWithTag("oneLineControl").fetchSemanticsNode().size.height

        // The design line break must survive (no flattening, no truncation).
        val rendered = adaptiveNode.config[SemanticsProperties.Text]?.firstOrNull()?.text.orEmpty()
        assertTrue(
            "the adaptive title must keep its design line breaks when the text fits " +
                "(rendered '${rendered.replace("\n", "\\n")}')",
            rendered == designText
        )
        val adaptiveHeight = adaptiveNode.size.height
        assertTrue(
            "the adaptive title must occupy exactly its two design lines, no more " +
                "(got ${adaptiveHeight}px, one line ${controlHeight}px)",
            adaptiveHeight > controlHeight + 2 && adaptiveHeight <= controlHeight * 2 + 2
        )
    }

    @Test
    fun captureKeepsAnOverflowingTitleOnTwoStaticLines() {
        val title = "One\nTwo\nThree"
        val previousCapture = rewindShareCaptureActive.value
        try {
            rewindShareCaptureActive.value = true
            composeRule.setContent {
                CompositionLocalProvider(LocalRewindActive provides true) {
                    RewindAdaptiveTitle(title, Color.White, 20.sp, modifier = Modifier.testTag("exportTitle"))
                }
            }
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithTag("exportTitle").performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                it(layouts)
            }
            assertEquals(2, layouts.single().lineCount)
            assertTrue(layouts.single().isLineEllipsized(1))
        } finally {
            composeRule.runOnIdle { rewindShareCaptureActive.value = previousCapture }
        }
    }
}
