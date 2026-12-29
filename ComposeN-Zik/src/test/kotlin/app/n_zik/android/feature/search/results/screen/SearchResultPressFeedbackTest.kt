package app.n_zik.android.feature.search.results.screen

import java.util.concurrent.TimeUnit

import android.app.Application
import android.os.Looper
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.R
import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.items.ItemContainer
import app.n_zik.android.design.items.nativeMediaFeedback
import app.n_zik.android.design.menu.dropdown.DropdownMenu
import app.n_zik.android.design.menu.dropdown.DropdownMenuRowFeedback
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.thumbnailShape

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [32])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchResultPressFeedbackTest {
    @get:Rule val compose = createComposeRule()
    private val radius = mutableStateOf(0f)

    @Test
    fun `list and grid result actions inset the live UI shape without losing edge taps or holds`() {
        var taps = 0
        var holds = 0
        fixture {
            Box(
                Modifier.size(120.dp, 48.dp).testTag("result")
                    .searchResultActions({ taps++ }, "Menu", { holds++ }),
            )
        }
        val result = compose.onNodeWithTag("result")
        val square = held(result)
        val x = square.width / 15
        val y = square.height / 24
        assertTrue(square[x, y].red > .03f)
        assertEquals(Color.Black, square[square.width / 40, square.height / 2])

        compose.runOnIdle { radius.value = 48f }
        val rounded = held(result)
        assertEquals(Color.Black, rounded[x, y])
        assertTrue(rounded[x, rounded.height / 2].red > .03f)
        result.performTouchInput { click(Offset(1f, center.y)) }
        result.performTouchInput { longClick() }
        compose.runOnIdle {
            assertEquals(1, taps)
            assertEquals(1, holds)
        }
    }

    @Test
    fun `dropdown feedback follows the UI corners and disabled items stay inert`() {
        val enabled = mutableStateOf(true)
        var taps = 0
        fixture {
            DropdownMenu.Item(iconId = R.drawable.pencil, customText = "Filter", enabled = enabled.value) {
                taps++
            }.Draw()
        }
        val item = compose.onNodeWithText("Filter")
        val square = held(item)
        assertTrue(square[2, 2].red > .03f)
        compose.runOnIdle { radius.value = 48f }
        val rounded = held(item)
        assertEquals(Color.Black, rounded[2, 2])
        assertTrue(rounded[2, rounded.height / 2].red > .03f)
        item.performTouchInput { click(Offset(1f, center.y)) }
        compose.runOnIdle { enabled.value = false }
        item.assertIsNotEnabled()
        val disabled = held(item)
        assertEquals(Color.Black, disabled[2, disabled.height / 2])
        item.performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, taps) }
    }

    @Test
    fun `native dropdown items and header rows accept taps at rounded corners`() {
        radius.value = 48f
        val clicks = mutableListOf<String>()
        fixture(rippleEnabled = false) {
            Column {
                DropdownMenu.Item(iconId = R.drawable.pencil, customText = "Filter") { clicks.add("item") }.Draw()
                DropdownMenuRowFeedback(
                    modifier = Modifier.size(180.dp, 56.dp).testTag("header"),
                    onClick = { clicks.add("header") },
                    onLongClickLabel = "Menu",
                    onLongClick = { clicks.add("hold") },
                ) { Box(it) }
            }
        }
        for (row in listOf(compose.onNodeWithText("Filter"), compose.onNodeWithTag("header"))) {
            row.performTouchInput {
                click(topLeft + Offset(1f, 1f))
                click(bottomRight - Offset(1f, 1f))
            }
        }
        compose.runOnIdle { assertEquals(listOf("item", "item", "header", "header"), clicks) }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-mdpi")
    fun `native search feedback reaches the artwork but keeps the result gutter`() = checkMediaActions(glass = false)

    @Test
    @Config(qualifiers = "w360dp-h800dp-mdpi")
    fun `Glass search feedback reaches the artwork but keeps the result gutter`() = checkMediaActions(glass = true)

    private fun checkMediaActions(glass: Boolean) {
        val grid = mutableStateOf(true)
        val wide = mutableStateOf(false)
        val settings = GlassSettings(enabled = glass, jellyEnabled = false)
        var taps = 0
        var holds = 0
        lateinit var root: View
        compose.setContent {
            root = LocalView.current.rootView
            val cover = if (grid.value) 0f else 48f
            val artist = if (grid.value) 48f else 0f
            CompositionLocalProvider(
                LocalAppearance provides Appearance.restore(listOf(null, null, cover, 48f, artist)),
                LocalContentColor provides Color.White,
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalGlassPreviewSettings provides settings,
            ) {
                GlassRippleProvider(settings) {
                    Box(Modifier.background(Color.Black)) {
                        val size = when {
                            !grid.value -> 80.dp
                            wide.value -> 108.dp
                            else -> 160.dp
                        }
                        val actions = Modifier.testTag("media").searchResultActions(
                            { taps++ }, "Menu", { holds++ },
                            artwork = searchResultArtwork(artist = !grid.value, size = size, grid = grid.value),
                        )
                        if (grid.value) resultGrid(actions, wide.value) else resultList(actions)
                    }
                }
            }
        }
        val result = compose.onNodeWithTag("media")
        val feedback = { if (glass) held(result) else compose.nativeMediaFeedback(result, root) }
        val idle = result.captureToImage().toPixelMap()
        val pressed = feedback()
        assertEquals(Color.Blue, idle[17, 9])
        assertTrue("album corner", pressed[17, 9] != idle[17, 9])
        assertTrue("inside only the outer UI outline", pressed[20, 10] != idle[20, 10])
        assertEquals(Color.Black, pressed[14, 9])
        assertEquals(Color.Black, pressed[2, 60])
        result.performTouchInput { click(Offset(17f, 9f)) }
        compose.runOnIdle { wide.value = true }
        val centered = feedback()
        assertEquals(Color.Black, centered[17, 9])
        assertTrue("centered album", centered[23, 9] != Color.Blue)
        compose.runOnIdle { grid.value = false }
        val list = result.captureToImage().toPixelMap()
        val selected = feedback()
        assertEquals(Color.Blue, list[162, 9])
        assertTrue("RTL artist", selected[162, 9] != list[162, 9])
        assertEquals(Color.Black, selected[17, 9])
        assertEquals(Color.Black, selected[178, 48])
        result.performTouchInput { longClick() }
        compose.runOnIdle {
            assertEquals(1, taps)
            assertEquals(1, holds)
        }
    }

    @Composable
    private fun resultGrid(actions: Modifier, wide: Boolean) {
        Column(
            Modifier.width(if (wide) 152.dp else 140.dp).padding(vertical = 8.dp).then(actions),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ItemContainer(true, if (wide) 108.dp else 160.dp) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(thumbnailShape()).background(Color.Blue))
            }
            Box(Modifier.size(80.dp, 24.dp))
        }
    }

    @Composable
    private fun resultList(actions: Modifier) {
        Row(Modifier.width(180.dp).then(actions).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Box(Modifier.size(80.dp).clip(artistThumbnailShape()).background(Color.Blue))
        }
    }

    private fun fixture(rippleEnabled: Boolean = true, content: @Composable () -> Unit) {
        val settings = GlassSettings(rippleEnabled = rippleEnabled, jellyEnabled = false)
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides Appearance.restore(listOf(null, null, 12f, radius.value, 48f)),
                LocalGlassPreviewSettings provides settings,
            ) {
                GlassRippleProvider(settings) {
                    Box(Modifier.background(Color.Black)) { content() }
                }
            }
        }
    }

    private fun held(item: SemanticsNodeInteraction): PixelMap {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        item.performTouchInput { down(center) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(240)
        val pixels = item.captureToImage().toPixelMap()
        item.performTouchInput { cancel() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        return pixels
    }
}
