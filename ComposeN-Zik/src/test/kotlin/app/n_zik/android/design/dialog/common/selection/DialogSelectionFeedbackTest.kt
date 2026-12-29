package app.n_zik.android.design.dialog.common.selection

import java.util.concurrent.TimeUnit

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DialogSelectionFeedbackTest {
    @get:Rule val compose = createComposeRule()

    private val rippleEnabled = mutableStateOf(true)
    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = Typography.fallback,
        thumbnailShape = RoundedCornerShape(0.dp),
        artistThumbnailShape = RoundedCornerShape(0.dp),
        uiRoundnessShape = CircleShape,
    )

    private fun content(body: @Composable () -> Unit) {
        compose.setContent {
            val settings = GlassSettings(rippleEnabled = rippleEnabled.value, jellyEnabled = false)
            MaterialTheme {
                CompositionLocalProvider(LocalAppearance provides appearance, LocalGlassPreviewSettings provides settings) {
                    GlassRippleProvider(settings) {
                        Column(Modifier.width(200.dp).background(Color.Black)) { body() }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun `native and compact tabs bound the glass press to the UI shape and select once`() {
        val selected = mutableStateOf(0)
        val clicks = mutableListOf<Int>()
        content {
            listOf(null, 8.dp).forEachIndexed { index, padding ->
                DialogTab(
                    selected = selected.value == index,
                    onClick = {
                        clicks.add(index)
                        selected.value = index
                    },
                    modifier = Modifier.testTag("tab$index"),
                    labelPadding = padding,
                ) { Text("Tab $index") }
            }
        }
        for (index in listOf(1, 0)) {
            val tab = compose.onNodeWithTag("tab$index")
            hold(tab, expectHighlight = true)
            tab.performTouchInput { up() }
            compose.mainClock.advanceTimeBy(1000)
            tab.assertIsSelected()
        }
        compose.runOnIdle { assertEquals(listOf(1, 0), clicks) }
    }

    @Test
    fun `native tabs keep their rectangular touch targets at rounded corners`() {
        rippleEnabled.value = false
        val clicks = mutableListOf<Int>()
        content {
            listOf(null, 8.dp).forEachIndexed { index, padding ->
                DialogTab(
                    selected = false,
                    onClick = { clicks.add(index) },
                    modifier = Modifier.width(180.dp).height(if (index == 0) 48.dp else 56.dp).testTag("tab$index"),
                    labelPadding = padding,
                ) { Text("Tab $index") }
            }
        }
        compose.mainClock.autoAdvance = true
        for (index in 0..1) {
            compose.onNodeWithTag("tab$index").performTouchInput {
                click(topLeft + Offset(1f, 1f))
                click(bottomRight - Offset(1f, 1f))
            }
        }
        compose.runOnIdle { assertEquals(listOf(0, 0, 1, 1), clicks) }
    }

    @Test
    fun `independent checkbox stays silent until glass ripple is enabled and cancels without a toggle`() {
        val choice = object : CheckboxDialog.Item() {
            override val id = "title"
            override val menuIconTitle: String
                @Composable get() = "Title"
        }
        rippleEnabled.value = false
        content { choice.ToolBarButton() }
        val row = compose.onNodeWithText("Title")
        hold(row, expectHighlight = false)
        row.performTouchInput { cancel() }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { rippleEnabled.value = true }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        row.assertIsOff()
        hold(row, expectHighlight = true)
        row.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(350)
        row.assertIsOn()
    }

    private fun hold(node: SemanticsNodeInteraction, expectHighlight: Boolean) {
        val idle = node.captureToImage().toPixelMap()
        node.performTouchInput { down(center) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(350)
        val held = node.captureToImage().toPixelMap()
        val x = held.width * 3 / 4
        val y = held.height / 2
        assertEquals(idle[1, 1], held[1, 1])
        assertEquals(idle[held.width - 2, 1], held[held.width - 2, 1])
        if (expectHighlight) assertNotEquals(idle[x, y], held[x, y]) else assertEquals(idle[x, y], held[x, y])
    }
}
