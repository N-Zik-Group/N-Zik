package app.n_zik.android.feature.home.screen.grid

import android.app.Application
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.feature.home.screen.feed.content.MoodItemColored
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MoodCardFeedbackTest {
    @get:Rule val compose = createComposeRule()
    private val mood = Innertube.Mood.Item("Calm", 0xFF00FF00, NavigationEndpoint.Endpoint.Browse(browseId = "calm"))

    @Test
    fun `grid gutter remains tappable but only the centered card paints feedback`() {
        var clicks = 0
        var loading by mutableStateOf(false)
        compose.setContent {
            MoodTheme(RectangleShape) {
                Box(Modifier.size(110.dp).background(Color.Blue).testTag("grid")) {
                    MoodGridItemColored(mood, { clicks++ }, thumbnailSizeDp = 110.dp, shimmer = loading)
                }
            }
        }
        val grid = compose.onNodeWithTag("grid")
        grid.performTouchInput { down(Offset(width * .07f, center.y)) }
        val held = grid.captureToImage().toPixelMap()
        assertEquals(Color.Blue, held[held.width / 15, held.height / 2])
        assertEquals(Color.Blue, held[held.width / 2, held.height / 15])
        assertEquals(Color.Red, held[held.width / 8, held.height / 8])
        assertEquals(Color.Red, held[held.width / 2, held.height / 2])
        grid.performTouchInput { up() }
        compose.runOnIdle {
            assertEquals(1, clicks)
            loading = true
        }
        compose.onNode(hasClickAction()).assertIsNotEnabled()
        grid.performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    fun `feed chip follows the live interface shape independently of circular artwork`() {
        var shape by mutableStateOf<Shape>(RectangleShape)
        compose.setContent {
            MoodTheme(shape) {
                Box(Modifier.size(170.dp, 66.dp).background(Color.Blue).testTag("chip")) {
                    MoodItemColored(mood, onClick = {})
                }
            }
        }
        val chip = compose.onNodeWithTag("chip")
        chip.performTouchInput { down(center) }
        val square = chip.captureToImage().toPixelMap()
        val x = square.width / 17
        val y = square.height / 6
        assertEquals(Color.Red, square[x, y])
        chip.performTouchInput { up() }
        compose.runOnIdle { shape = CircleShape }
        chip.performTouchInput { down(center) }
        val round = chip.captureToImage().toPixelMap()
        assertEquals(Color.Blue, round[x, y])
        assertEquals(Color.Red, round[round.width / 2, round.height / 2])
        chip.performTouchInput { up() }
    }

    @Composable
    private fun MoodTheme(shape: Shape, content: @Composable () -> Unit) {
        CompositionLocalProvider(
            LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, CircleShape, shape, CircleShape),
            LocalGlassPreviewSettings provides GlassSettings(enabled = false),
            LocalIndication provides SolidFeedback,
            content = content,
        )
    }

    private object SolidFeedback : IndicationNodeFactory {
        override fun equals(other: Any?): Boolean = other === this
        override fun hashCode(): Int = System.identityHashCode(this)
        override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource)
    }

    private class PressNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
        private var pressed by mutableStateOf(false)

        override fun onAttach() {
            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                source.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> pressed = true
                        is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            if (pressed) drawRect(Color.Red)
        }
    }
}
