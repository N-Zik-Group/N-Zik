package app.n_zik.android.components.ui.screens.rewind.slides

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class RewindSlideTextFitTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun heroTitleIsClampedToSlideWidthOnNarrowScreen() {
        val name = "x".repeat(40)
        val density = arrayOf(Density(1f, 1f))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            density[0] = LocalDensity.current
            Box(Modifier.width(320.dp)) {
                val textScale = rememberRewindScale()
                Box(Modifier.testTag("heroLine")) {
                    Text(
                        text = name,
                        color = Color.White,
                        fontSize = textScale.size(50.sp),
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth(0.90f)
                            .rewindHeroLine()
                    )
                }
            }
        }

        val capPx = with(density[0]) { (320.dp * 0.90f).toPx() }
        val heroWidth = composeRule.onNodeWithTag("heroLine").fetchSemanticsNode().size.width

        assertTrue(
            "the hero line must be clamped to 90% of the slide content width " +
                "(got ${heroWidth}px, cap ${capPx}px)",
            heroWidth <= capPx + 2
        )
        assertTrue(
            "the clamped hero line must reach the cap instead of shrinking below it " +
                "(a width under the cap would mean the overflow did not happen at all)",
            heroWidth >= capPx - 2
        )
    }

    @Test
    fun liveScaleAtNarrowViewportShrinksBaseSizes() {
        val captured = arrayOf<RewindTextScale?>(null)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            captured[0] = rememberRewindScale()
        }
        val scale = captured[0] ?: error("the live scale must be available in the deck composition")

        val narrow = scale.size(50.sp)
        assertTrue(
            "the live 360dp scale must shrink a 50sp hero base below the base " +
                "(got ${narrow.value}sp)",
            narrow.value < 50f
        )
        assertEquals(
            "the reference scale must return the base size exactly",
            50f,
            RewindTextScale(REWIND_TEXT_REFERENCE_WIDTH_DP, 1f).size(50.sp).value,
            0.001f
        )
        assertTrue(
            "the legibility floor must be held for a caption base (7sp): " +
                "got ${scale.size(7.sp).value}sp",
            scale.size(7.sp).value >= 7f * RewindTextTier.CAPTION.minFactor - 0.001f
        )
    }

    @Test
    fun emptyStateStaysSingleLineHeroOnNarrowScreen() {
        val title = "x".repeat(40)
        val body = "This deck has nothing to show for the selected period yet."
        val density = arrayOf(Density(1f, 1f))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            density[0] = LocalDensity.current
            val textScale = rememberRewindScale()
            Column(Modifier.width(320.dp)) {
                // Control: the empty-state's scaled hero size, an equally long text,
                // forced to one line - the empty-state title must measure like it.
                Text(
                    text = "y".repeat(40),
                    color = Color.White,
                    fontSize = textScale.size(34.sp),
                    lineHeight = textScale.size(34.sp),
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("controlLine")
                )
                RewindEmptyState(
                    title = title,
                    body = body,
                    foreground = Color.White,
                    accent = Color(0xFFC8F03C)
                )
            }
        }

        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithText(body).assertIsDisplayed()

        val titleNode = composeRule.onNodeWithText(title).fetchSemanticsNode()
        val controlHeight = composeRule.onNodeWithTag("controlLine").fetchSemanticsNode().size.height

        assertTrue(
            "the empty-state hero title must stay on one line on a narrow screen " +
                "(title ${titleNode.size.height}px, single-line control ${controlHeight}px)",
            titleNode.size.height <= controlHeight + 2
        )
    }

}
