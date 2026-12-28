package app.n_zik.android.design.glass.actions

import android.app.Application
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.backdrop.drawing.drawPlainBackdrop
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.glass.overlay.GlassMenuEntry
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.overlay.GlassSceneContent
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.styling.DefaultDarkColorPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
// API 32 exercises native geometry without Robolectric's unsupported API 33 AGSL color layout.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassActionGroupTest {
    @Test
    fun menuNeighborShiftsMirrorAndStayWithinTheScreen() {
        val anchor = Rect(43f, 0f, 83f, 40f)
        val menu = Rect(0f, 0f, 180f, 90f)
        assertEquals(-3f, leadingMenuShift(anchor, menu, 180, false, 3, 1, true), 0f)
        assertEquals(10f, trailingMenuShift(anchor, menu, 180, false, 3, 1), 0f)
        assertEquals(-10f, leadingMenuShift(anchor, menu, 180, true, 3, 1, true), 0f)
        assertEquals(3f, trailingMenuShift(anchor, menu, 180, true, 3, 1), 0f)
        assertEquals(0f, leadingMenuShift(anchor, null, 180, false, 2, 1, false), 0f)
        assertEquals(0f, trailingMenuShift(anchor, null, 180, false, 3, 1), 0f)
    }

    private val glassActionNeighborScenarios by lazy { GlassActionNeighborScenarios(compose) }

    @Test fun leftToRightAndMirroredMenuMotionUseOppositePhysicalOffsets() =
        glassActionNeighborScenarios.leftToRightAndMirroredMenuMotionUseOppositePhysicalOffsets()

    @Test fun `RTL middle action leaves material behind both mirrored neighbors only`() =
        glassActionNeighborScenarios.`RTL middle action leaves material behind both mirrored neighbors only`()

    @get:Rule val compose = createComposeRule()

    @Test fun `native vertical header cells let their parent scroll while glass cells retain drags`() {
        val native = mutableStateOf(true)
        var observedScroll: androidx.compose.foundation.ScrollState? = null
        var clicks = 0
        compose.setContent {
            glassActionNeighborScenarios.AppearanceProvider {
                androidx.compose.runtime.key(native.value) {
                    val scroll = androidx.compose.foundation.rememberScrollState()
                    SideEffect { observedScroll = scroll }
                    androidx.compose.foundation.layout.Column(Modifier.size(120.dp).verticalScroll(scroll)) {
                        GlassVerticalActionGroup(GlassSettings(enabled = !native.value,
                            quality = GlassQuality.Performance), GlassArea.Header) {
                            GlassActionGroupItem({ clicks++ }, Modifier.testTag("header.drag"),
                                nativeIndication = native.value) { Box(Modifier.size(20.dp)) }
                        }
                        Box(Modifier.size(120.dp, 500.dp))
                    }
                }
            }
        }
        for (isNative in listOf(true, false)) {
            compose.runOnIdle { native.value = isNative }
            compose.onNodeWithTag("header.drag").performTouchInput {
                down(center)
                moveTo(center - Offset(0f, 100f), delayMillis = 300)
                up()
            }
            compose.runOnIdle {
                assertEquals(0, clicks)
                if (isNative) assertTrue(requireNotNull(observedScroll).value > 0)
                else assertEquals(0, requireNotNull(observedScroll).value)
            }
        }
    }

    @Test fun `group samples child free container before supplied backdrop and preserves fallback and off`() {
        val container = mutableStateOf(true)
        val global = mutableStateOf(true)
        val glass = mutableStateOf(true)
        compose.setContent {
            glassActionNeighborScenarios.AppearanceProvider {
                val red = rememberCanvasBackdrop { drawRect(Color.Red) }
                val blue = rememberCanvasBackdrop { drawRect(Color.Blue) }
                CompositionLocalProvider(LocalGlassContainerBackdrop provides if (container.value) red else null,
                    LocalGlassBackdrop provides if (global.value) blue else null) {
                    Box(Modifier.background(Color.Green)) {
                        GlassActionGroup(GlassSettings(enabled = glass.value, film = 0f, rim = 0f,
                            blur = 0f, vibrancy = 0f), GlassArea.ActionButtons, Modifier.testTag("source.group")) {
                            repeat(2) { GlassActionGroupItem({}) {} }
                        }
                    }
                }
            }
        }
        fun pixel(): Color {
            val pixels = compose.onNodeWithTag("source.group").captureToImage().toPixelMap()
            return pixels[pixels.width / 4, pixels.height / 2]
        }
        assertEquals(Color.Red, pixel())
        compose.runOnIdle { container.value = false }
        assertEquals(Color.Blue, pixel())
        compose.runOnIdle { global.value = false }
        assertEquals(DefaultDarkColorPalette.background0, pixel())
        compose.runOnIdle { container.value = true; global.value = true; glass.value = false }
        assertEquals(Color.Green, pixel())
    }

    @Test fun `dropdown scene sample removes profile pixels when the measured menu takes ownership`() {
        val host = GlassMenuHostState()
        val trigger = GlassMenuTriggerState()
        val id = Any()
        compose.setContent {
            glassActionNeighborScenarios.AppearanceProvider {
                CompositionLocalProvider(LocalGlassMenuHost provides host) {
                    Box(Modifier.size(88.dp, 40.dp)) {
                        GlassSceneContent(host, enabled = true) {
                            Box(Modifier.fillMaxSize().background(Color.Red))
                            GlassActionGroup(GlassSettings(enabled = true, quality = GlassQuality.Performance, film = 1f),
                                GlassArea.Header, trailingTrigger = trigger) {
                                GlassActionGroupItem({}) { }
                                GlassActionGroupItem({}, menuTrigger = trigger) {
                                    Box(Modifier.size(20.dp).background(Color.Blue))
                                }
                            }
                        }
                        host.sceneBackdrop?.let { source ->
                            Box(Modifier.fillMaxSize().testTag("sampledScene").drawPlainBackdrop(
                                backdrop = source, shape = { RectangleShape }, effects = {},
                            ))
                        }
                    }
                }
            }
        }
        compose.runOnIdle {
            host.show(GlassMenuEntry(id, trigger.bounds, GlassSettings(), {}, {},
                trigger = trigger, shape = RectangleShape))
        }
        compose.waitForIdle()
        val claimed = compose.onNodeWithTag("sampledScene").captureToImage().toPixelMap()
        assertEquals("unmeasured source remains visible", Color.Blue, claimed[claimed.width * 3 / 4, claimed.height / 2])
        compose.runOnIdle { trigger.updateMenuBounds(id, trigger.bounds) }
        compose.waitForIdle()
        val transferred = compose.onNodeWithTag("sampledScene").captureToImage().toPixelMap()
        assertEquals("sampled scene follows source removal without preserving a ghost avatar", Color.Red,
            transferred[transferred.width * 3 / 4, transferred.height / 2])
    }

    @Test fun `shared capsule keeps three distinct click targets`() {
        val clicks = IntArray(3)
        compose.setContent {
            glassActionNeighborScenarios.AppearanceProvider {
                GlassActionGroup(GlassSettings(enabled = true, quality = GlassQuality.Performance), GlassArea.ActionButtons,
                    modifier = Modifier.testTag("group")) {
                    repeat(3) { index ->
                        GlassActionGroupItem({ clicks[index]++ }, Modifier.testTag("action.$index")) { }
                    }
                }
            }
        }
        compose.onNodeWithTag("group").assertWidthIsEqualTo(132.dp).assertHeightIsEqualTo(40.dp)
        repeat(3) { index ->
            compose.onNodeWithTag("action.$index").assertWidthIsEqualTo(44.dp).assertHeightIsEqualTo(40.dp)
                .performTouchInput { click() }
        }
        compose.runOnIdle { assertEquals(listOf(1, 1, 1), clicks.toList()) }
    }

    @Test fun `grouped and standalone cells share the same liquid response`() =
        glassActionNeighborScenarios.`grouped and standalone cells share the same liquid response`()

    @Test fun `group press uses liquid expansion while material hit targets and profile anchor stay fixed`() =
        glassActionNeighborScenarios.`group press uses liquid expansion while material hit targets and profile anchor stay fixed`()

    @Test fun `transferred profile removes trailing material without moving its source anchor`() =
        glassActionNeighborScenarios.`transferred profile removes trailing material without moving its source anchor`()

    @Test fun `single profile transfers its whole surface and returns without a phantom neighbor`() =
        glassActionNeighborScenarios.`single profile transfers its whole surface and returns without a phantom neighbor`()

    @Test fun `action area modes update material while preserving cell bounds`() {
        val config = mutableStateOf(GlassSettings(enabled = true, quality = GlassQuality.Performance, film = 1f))
        compose.setContent {
            glassActionNeighborScenarios.AppearanceProvider {
                Box(Modifier.background(Color.Red).testTag("host")) {
                    GlassActionGroup(config.value, GlassArea.ActionButtons) {
                        GlassActionGroupItem({}, Modifier.testTag("action")) { Box(Modifier.size(8.dp).background(Color.Blue)) }
                    }
                }
            }
        }
        val bounds = compose.onNodeWithTag("action").fetchSemanticsNode().boundsInRoot
        val rendered = mutableMapOf<GlassAreaMode, List<Color>>()
        GlassAreaMode.entries.forEach { mode ->
            compose.runOnIdle { config.value = config.value.copy(areaModes = mapOf(GlassArea.ActionButtons to mode)) }
            assertEquals(bounds, compose.onNodeWithTag("action").fetchSemanticsNode().boundsInRoot)
            val pixels = compose.onNodeWithTag("host").captureToImage().toPixelMap()
            rendered[mode] = (0 until pixels.height).flatMap { y -> (0 until pixels.width).map { x -> pixels[x, y] } }
            val fill = pixels[pixels.width / 4, pixels.height / 2]
            if (mode.hasMaterial) assertNotEquals(Color.Red, fill) else assertEquals(Color.Red, fill)
            assertEquals(Color.Blue, pixels[pixels.width / 2, pixels.height / 2])
        }
        assertNotEquals(rendered[GlassAreaMode.Disabled], rendered[GlassAreaMode.ContourOnly])
        assertNotEquals(rendered[GlassAreaMode.GlassOnly], rendered[GlassAreaMode.GlassAndContour])
    }

    @Test fun `returning profile elastically reforms the drawn pane while anchors stay fixed`() =
        glassActionNeighborScenarios.`returning profile elastically reforms the drawn pane while anchors stay fixed`()

    @Test fun `reopening cancels the neck and reduced motion returns directly to the full capsule`() =
        glassActionNeighborScenarios.`reopening cancels the neck and reduced motion returns directly to the full capsule`()

    @Test fun `header neighbor follows continuous positions on release and interrupted rejoin`() {
        glassActionNeighborScenarios.assertHeaderNeighborMotion(native = false)
    }

    @Test fun `native header neighbor shares continuous motion without forcing cell size`() {
        glassActionNeighborScenarios.assertHeaderNeighborMotion(native = true)
    }

    @Test fun `middle globe splits glass neighbors on their own side then returns before fusion`() {
        glassActionNeighborScenarios.assertMiddleNeighbors(native = false)
    }

    @Test fun `middle globe splits native neighbors without changing native controls`() {
        glassActionNeighborScenarios.assertMiddleNeighbors(native = true)
    }

    @Test fun `middle globe keeps glass neighbors visible at the right screen edge`() {
        glassActionNeighborScenarios.assertMiddleNeighbors(native = false, atRightEdge = true)
    }

    @Test fun `middle globe keeps native neighbors visible at the right screen edge`() {
        glassActionNeighborScenarios.assertMiddleNeighbors(native = true, atRightEdge = true)
    }

    @Test fun `native group cells inherit indication and retain glyph size during press`() {
        var indications = 0
        val indication = object : IndicationNodeFactory {
            override fun equals(other: Any?) = other === this
            override fun hashCode() = System.identityHashCode(this)
            override fun create(interactionSource: InteractionSource): DelegatableNode {
                indications++
                return object : Modifier.Node(), DrawModifierNode {
                    override fun ContentDrawScope.draw() { drawContent() }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            glassActionNeighborScenarios.AppearanceProvider {
                CompositionLocalProvider(LocalIndication provides indication) {
                    GlassActionGroupItem({}, Modifier.testTag("native.ripple"), nativeIndication = true) {
                        Box(Modifier.size(20.dp).testTag("native.ink"))
                    }
                }
            }
        }
        val glyph = compose.onNodeWithTag("native.ink", useUnmergedTree = true)
        val bounds = glyph.fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("native.ripple").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(160)
        assertTrue("native cell must use its surrounding indication", indications > 0)
        assertEquals("native press must retain classic glyph geometry", bounds, glyph.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("native.ripple").performTouchInput { up() }
    }

    @Test fun `native vertical header retains cells without drawing a capsule fill`() {
        compose.setContent {
            glassActionNeighborScenarios.AppearanceProvider {
                Box(Modifier.background(Color.Red).testTag("native.vertical")) {
                    GlassVerticalActionGroup(GlassSettings(enabled = false), GlassArea.Header) {
                        GlassActionGroupItem({}) { }
                        GlassActionGroupItem({}) { Box(Modifier.size(12.dp).background(Color.Blue)) }
                    }
                }
            }
        }
        compose.onNodeWithTag("native.vertical").assertWidthIsEqualTo(44.dp).assertHeightIsEqualTo(80.dp)
        val pixels = compose.onNodeWithTag("native.vertical").captureToImage().toPixelMap()
        assertEquals(Color.Red, pixels[pixels.width / 2, pixels.height / 4])
        assertEquals(Color.Red, pixels[pixels.width / 4, pixels.height * 3 / 4])
        assertEquals(Color.Blue, pixels[pixels.width / 2, pixels.height * 3 / 4])
    }

    @Test fun `vertical profile rejoins promptly without moving its source`() =
        glassActionNeighborScenarios.`vertical profile rejoins promptly without moving its source`()

    @Test fun `vertical profile transfer clears only its middle cell`() =
        glassActionNeighborScenarios.`vertical profile transfer clears only its middle cell`()

}
