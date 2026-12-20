package app.n_zik.android.components.glass.toolbar

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.components.navigation.header.TabToolBar
import app.n_zik.android.components.tab.toolbar.Button
import app.n_zik.android.components.ui.toolbar.ToolbarGlyph

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NativeToolbarAnimationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `toolbar tint progresses between states without duplicating the label`() {
        val tint = mutableStateOf(Color.Red)
        val painter = ColorPainter(Color.White)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ToolbarGlyph(painter, "Shuffle", Modifier.size(24.dp).testTag("glyph"), tint.value)
        }

        fun center() = compose.onNodeWithTag("glyph").captureToImage().toPixelMap().let {
            it[it.width / 2, it.height / 2]
        }

        assertEquals(Color.Red, center())
        compose.runOnIdle { tint.value = Color.Blue }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(80)
        val intermediate = center()
        assertTrue("Expected an intermediate tint, was $intermediate",
            intermediate.red > 0f && intermediate.blue > 0f)
        compose.onNodeWithContentDescription("Shuffle").assertExists()
        compose.mainClock.advanceTimeBy(200)
        assertEquals(Color.Blue, center())
    }

    @Test fun `refreshing the painter for the same action keeps the glyph opaque`() {
        val generation = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val painter = ColorPainter(if (generation.value) Color.Green else Color.Red)
            ToolbarGlyph(painter, "Select", Modifier.size(24.dp).testTag("glyph"), Color.White)
        }
        compose.runOnIdle { generation.value = true }
        compose.mainClock.advanceTimeBy(64)
        val pixels = compose.onNodeWithTag("glyph").captureToImage().toPixelMap()
        assertEquals(Color.White, pixels[pixels.width / 2, pixels.height / 2])
    }

    @Test fun `removing an action keeps the remaining button composition`() {
        val showFirst = mutableStateOf(true)
        var trailingCompositions = 0
        compose.setContent {
            val first = object : Button {
                @Composable override fun ToolBarButton() {
                    Box(Modifier.size(40.dp))
                }
            }
            val trailing = object : Button {
                @Composable override fun ToolBarButton() {
                    val generation = remember { ++trailingCompositions }
                    Box(Modifier.size(40.dp).testTag("trailing-$generation"))
                }
            }
            Box(Modifier.width(200.dp)) {
                TabToolBar.Buttons(if (showFirst.value) listOf(first, trailing) else listOf(trailing))
            }
        }

        compose.onNodeWithTag("trailing-1").assertExists()
        compose.runOnIdle { showFirst.value = false }
        compose.onNodeWithTag("trailing-1").assertExists()
    }

    @Test fun `fresh native button instances keep one toolbar and use latest callbacks`() {
        val generation = mutableStateOf(0)
        var clickedGeneration = -1
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val value = generation.value
            val controls = List(2) { index -> object : Button {
                @Composable override fun ToolBarButton() {
                    Box(Modifier.size(40.dp).testTag("native.$index")
                        .clickable { clickedGeneration = value })
                }
            } }
            Box(Modifier.width(200.dp)) { TabToolBar.Buttons(controls) }
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onAllNodes(hasClickAction()).assertCountEquals(2)
        repeat(3) { value ->
            compose.runOnIdle { generation.value = value + 1 }
            compose.mainClock.advanceTimeByFrame()
            // An identity based transition retains both outgoing and incoming controls.
            compose.onAllNodes(hasClickAction()).assertCountEquals(2)
            compose.onNodeWithTag("native.0").performClick()
            compose.runOnIdle { assertEquals(value + 1, clickedGeneration) }
        }
    }
}
