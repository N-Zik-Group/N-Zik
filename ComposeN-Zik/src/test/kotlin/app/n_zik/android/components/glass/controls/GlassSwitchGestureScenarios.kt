package app.n_zik.android.components.glass.controls

import java.io.File
import kotlin.math.abs
import android.graphics.Bitmap
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.components.ui.toggles.Switch
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography

internal class GlassSwitchGestureScenarios(
    private val compose: ComposeContentTestRule,
    private val settings: MutableState<GlassSettings>,
    private val roundness: MutableState<Dp>,
) {

    @Composable fun Theme(content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(roundness.value)
        CompositionLocalProvider(LocalGlassPreviewSettings provides settings.value,
            LocalAppearance provides Appearance(colorPalette = DefaultDarkColorPalette, typography = Typography.fallback,
                thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape)) { content() }
    }

    fun `vertical swipe beginning on a switch scrolls its parent without changing the switch`() {
        val scroll = ScrollState(0)
        var calls = 0
        compose.setContent { Theme {
            Column(Modifier.size(160.dp, 120.dp).verticalScroll(scroll)) {
                Switch(false, { calls++ }, Modifier.testTag("scroll-switch"))
                Spacer(Modifier.size(160.dp, 320.dp))
            }
        } }
        compose.onNodeWithTag("scroll-switch").performTouchInput {
            swipe(Offset(width / 2f, height * .9f), Offset(width / 2f, height * .1f))
        }
        compose.runOnIdle {
            assertTrue("The parent must consume the vertical movement", scroll.value > 0)
            assertEquals(0, calls)
        }
    }

    fun `direct toggle clicks and drags emit once while cancellation and vertical swipes do not`() {
        val checked = mutableStateOf(false)
        var calls = 0
        compose.setContent { Theme {
            Switch(checked.value, { checked.value = it; calls++ }, Modifier.testTag("switch"))
        } }
        val node = compose.onNodeWithTag("switch")
        node.assertIsOff().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        node.performClick().assertIsOn()
        assertEquals(1, calls)
        node.performTouchInput { swipe(Offset(width * .8f, height / 2f), Offset(width * .1f, height / 2f)) }
        node.assertIsOff()
        assertEquals(2, calls)
        node.performTouchInput { swipe(Offset(width / 2f, height * .9f), Offset(width / 2f, height * .1f)) }
        assertEquals(2, calls)
        node.performTouchInput { down(center); moveBy(Offset(30f, 0f)); cancel() }
        node.assertIsOff()
        assertEquals(2, calls)
    }

    fun `controlled owners may reject a drag and update checked during it in either renderer`() {
        val checked = mutableStateOf(false)
        var calls = 0
        compose.setContent { Theme { Switch(checked.value, { calls++ }, Modifier.testTag("switch"),
            checkedThumbColor = Color.White, uncheckedThumbColor = Color.White) } }
        val node = compose.onNodeWithTag("switch")
        fun pixels() = node.captureToImage().toPixelMap().let { map ->
            List(map.height) { y -> List(map.width) { x -> map[x, y] } }
        }
        listOf(true, false).forEach { glass ->
            compose.runOnIdle { settings.value = settings.value.copy(enabled = glass); checked.value = false }
            val resting = pixels()
            val before = calls
            node.performTouchInput { swipe(Offset(width * .1f, height / 2f), Offset(width * .9f, height / 2f)) }
            node.assertIsOff()
            assertEquals(before + 1, calls)
            assertEquals("Rejected request must return to its owner's endpoint", resting, pixels())
            node.performTouchInput { down(center); moveBy(Offset(40f, 0f)) }
            compose.runOnIdle { checked.value = true }
            node.performTouchInput { up() }
            node.assertIsOn()
            assertEquals("External matching endpoint must not generate a duplicate request", before + 1, calls)
        }
    }

    fun `layout direction change cancels active drag and restores authoritative endpoint`() {
        val direction = mutableStateOf(LayoutDirection.Ltr)
        var calls = 0
        compose.setContent { Theme { CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
            Switch(false, { calls++ }, Modifier.testTag("switch"))
        } } }
        val node = compose.onNodeWithTag("switch")
        node.performTouchInput { down(center); moveBy(Offset(40f, 0f)) }
        compose.runOnIdle { direction.value = LayoutDirection.Rtl }
        node.performTouchInput { cancel() }
        node.assertIsOff()
        assertEquals(0, calls)
        node.performTouchInput { swipe(Offset(width * .9f, height / 2f), Offset(width * .1f, height / 2f)) }
        assertEquals("A new drag must start from authoritative OFF", 1, calls)
    }

    fun `RTL reverses dragging and disabled switch emits no changes`() {
        val checked = mutableStateOf(false)
        val enabled = mutableStateOf(true)
        var calls = 0
        compose.setContent { Theme {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Switch(checked.value, { checked.value = it; calls++ }, Modifier.testTag("switch"), enabled = enabled.value)
            }
        } }
        val node = compose.onNodeWithTag("switch")
        node.performTouchInput { swipe(Offset(width * .9f, height / 2f), Offset(width * .1f, height / 2f)) }
        node.assertIsOn()
        assertEquals(1, calls)
        compose.runOnIdle { enabled.value = false }
        node.assertIsNotEnabled().performClick()
        node.performTouchInput { swipe(Offset(width * .1f, height / 2f), Offset(width * .9f, height / 2f)) }
        node.assertIsOn()
        assertEquals(1, calls)
    }

    fun `RTL mirrors the resting thumb in both classic and glass switches`() {
        val checked = mutableStateOf(false)
        val thumbColor = Color.Magenta
        compose.setContent { Theme {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Switch(checked.value, null, Modifier.testTag("mirror-thumb"),
                    checkedThumbColor = thumbColor, uncheckedThumbColor = thumbColor)
            }
        } }
        val switch = compose.onNodeWithTag("mirror-thumb")
        for (glass in listOf(false, true)) {
            compose.runOnIdle {
                settings.value = settings.value.copy(enabled = glass)
                checked.value = false
            }
            val expectedColor = if (glass) Color.White else thumbColor
            fun assertThumbOnRight(onRight: Boolean) {
                compose.waitForIdle()
                val pixels = switch.captureToImage().toPixelMap()
                val left = pixels[(pixels.width * .27f).toInt(), pixels.height / 2]
                val right = pixels[(pixels.width * .73f).toInt(), pixels.height / 2]
                assertEquals(expectedColor, if (onRight) right else left)
                assertNotEquals(expectedColor, if (onRight) left else right)
            }
            assertThumbOnRight(true)
            compose.runOnIdle { checked.value = true }
            assertThumbOnRight(false)
        }
    }

    fun `classic and contour switches support drag RTL and cancellation without duplicate actions`() {
        val checked = mutableStateOf(false)
        val direction = mutableStateOf(LayoutDirection.Ltr)
        val enabled = mutableStateOf(true)
        settings.value = settings.value.copy(enabled = false)
        var calls = 0
        compose.setContent { Theme {
            CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
                Switch(checked.value, { checked.value = it; calls++ }, Modifier.testTag("switch"), enabled = enabled.value)
            }
        } }
        val node = compose.onNodeWithTag("switch")
        node.performTouchInput { swipe(Offset(width * .1f, height / 2f), Offset(width * .9f, height / 2f)) }
        node.assertIsOn()
        assertEquals(1, calls)
        node.performTouchInput { swipe(Offset(width / 2f, height * .9f), Offset(width / 2f, height * .1f)) }
        node.performTouchInput { down(center); moveBy(Offset(-30f, 0f)); cancel() }
        assertEquals(1, calls)
        compose.runOnIdle {
            direction.value = LayoutDirection.Rtl
            settings.value = settings.value.copy(enabled = true, areaModes = mapOf(GlassArea.Switches to GlassAreaMode.ContourOnly))
        }
        node.performTouchInput { swipe(Offset(width * .1f, height / 2f), Offset(width * .9f, height / 2f)) }
        node.assertIsOff()
        assertEquals(2, calls)
        compose.runOnIdle { enabled.value = false }
        node.performClick()
        assertEquals(2, calls)
    }

    fun `grabbing an interrupted transition starts at the displayed position in both renderers`() {
        val checked = mutableStateOf(false)
        settings.value = settings.value.copy(jellyEnabled = false, rippleEnabled = false)
        compose.mainClock.autoAdvance = false
        compose.setContent { Theme {
            Box(Modifier.size(128.dp, 96.dp).background(Color.Black).testTag("grab-stage"), contentAlignment = Alignment.Center) {
                Switch(checked.value, { checked.value = it }, Modifier.testTag("switch"),
                    checkedThumbColor = Color.White, uncheckedThumbColor = Color.White)
            }
        } }
        val node = compose.onNodeWithTag("switch")
        fun center(name: String): Float {
            val image = compose.onNodeWithTag("grab-stage").captureToImage()
            val directory = File("build/test-artifacts/glass-switch").apply { mkdirs() }
            File(directory, "$name.png").outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
            val pixels = image.toPixelMap()
            val thumbPixels = buildList {
                for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                    val color = pixels[x, y]
                    val minimum = minOf(color.red, color.green, color.blue)
                    val maximum = maxOf(color.red, color.green, color.blue)
                    if (minimum > .6f && maximum - minimum < .04f) add(x)
                }
            }
            assertTrue("The stage must contain the thumb, including its native pressed tint: $name", thumbPixels.isNotEmpty())
            return (thumbPixels.min() + thumbPixels.max()) / 2f
        }
        listOf(true, false).forEach { glass ->
            compose.runOnIdle { checked.value = false; settings.value = settings.value.copy(enabled = glass) }
            compose.mainClock.advanceTimeBy(400)
            compose.runOnIdle { checked.value = true }
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeBy(50)
            val before = center("grab-$glass-before")
            node.performTouchInput { down(center); moveBy(Offset(10f, 0f)) }
            compose.mainClock.advanceTimeByFrame()
            val after = center("grab-$glass-after")
            assertTrue("Grab must not jump to the checked endpoint, glass=$glass: $before -> $after", abs(after - before) < 8f)
            node.performTouchInput { cancel() }
            compose.mainClock.advanceTimeBy(400)
        }
    }
}
