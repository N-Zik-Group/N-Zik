package app.n_zik.android.components.glass.actions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.profile.GlassProfileTransferScenarios
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.controls.LiquidButton
import app.n_zik.android.components.glass.menu.GlassMenuTrigger
import app.n_zik.android.components.glass.menu.GlassMenuTriggerState
import app.n_zik.android.enums.appearance.FontType
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf

internal class GlassActionNeighborScenarios(
    private val compose: ComposeContentTestRule,
) {

    private val glassProfileTransferScenarios by lazy {
        GlassProfileTransferScenarios(compose, this)
    }

    fun leftToRightAndMirroredMenuMotionUseOppositePhysicalOffsets() {
        assertEquals(-12, glassGroupPhysicalOffset(-12.4f, mirrored = false))
        assertEquals(12, glassGroupPhysicalOffset(-12.4f, mirrored = true))
        assertEquals(-18, glassGroupPhysicalOffset(18f, mirrored = true))
    }

    fun `RTL middle action leaves material behind both mirrored neighbors only`() {
        val trigger = GlassMenuTriggerState()
        val owner = Any()
        compose.setContent {
            AppearanceProvider {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.background(Color.Red).testTag("rtl.group")) {
                        GlassActionGroup(GlassSettings(quality = GlassQuality.Performance, film = 1f),
                            GlassArea.ActionButtons, trailingTrigger = trigger, menuActionCount = 3,
                            menuTriggerIndex = 1, filmColor = Color.Blue) {
                            repeat(3) { index ->
                                GlassActionGroupItem({}, menuTrigger = trigger.takeIf { index == 1 }, groupIndex = index) {}
                            }
                        }
                    }
                }
            }
        }
        compose.runOnIdle {
            trigger.claim(owner)
            trigger.updateMenuBounds(owner, trigger.bounds)
        }
        val pixels = compose.onNodeWithTag("rtl.group").captureToImage().toPixelMap()
        val middle = pixels.height / 2
        assertNotEquals(Color.Red, pixels[pixels.width / 6, middle])
        assertEquals(Color.Red, pixels[pixels.width / 2, middle])
        assertNotEquals(Color.Red, pixels[pixels.width * 5 / 6, middle])
    }

    fun `grouped and standalone cells share the same liquid response`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppearanceProvider {
                androidx.compose.foundation.layout.Column {
                    val settings = GlassSettings(quality = GlassQuality.Performance, film = 1f)
                    Box(Modifier.size(100.dp, 64.dp).background(Color.Red).testTag("group.scene"),
                        contentAlignment = Alignment.Center) {
                        GlassActionGroup(settings, GlassArea.ActionButtons) {
                            GlassActionGroupItem({}, Modifier.testTag("group.cell")) {
                                Box(Modifier.size(20.dp).background(Color.Blue).testTag("group.glyph"))
                            }
                        }
                    }
                    Box(Modifier.size(100.dp, 64.dp).background(Color.Red).testTag("standalone.scene"),
                        contentAlignment = Alignment.Center) {
                        LiquidButton({}, null, Modifier.size(GlassActionCellWidth, GlassActionCellHeight).testTag("standalone.cell"),
                            settings = settings, contentHeight = GlassActionCellHeight, contentPadding = 0.dp) {
                            Box(Modifier.size(20.dp).background(Color.Blue).testTag("standalone.glyph"))
                        }
                    }
                }
            }
        }
        fun visibleBounds(tag: String) = blueGlyphBounds(compose.onNodeWithTag(tag).captureToImage())
        val initialGroup = visibleBounds("group.scene")
        val initialStandalone = visibleBounds("standalone.scene")
        val groupAnchor = compose.onNodeWithTag("group.glyph", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("group.cell").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(300)
        val groupScale = visibleBounds("group.scene").width / initialGroup.width
        assertEquals("Drawing motion preserves the grouped glyph anchor", groupAnchor,
            compose.onNodeWithTag("group.glyph", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("group.cell").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1500)
        compose.onNodeWithTag("standalone.cell").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(300)
        val standaloneScale = visibleBounds("standalone.scene").width / initialStandalone.width
        assertTrue(groupScale > 1f)
        assertEquals(groupScale, standaloneScale, .01f)
        compose.onNodeWithTag("standalone.cell").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1500)
        assertEquals(initialGroup, visibleBounds("group.scene"))
        assertEquals(initialStandalone, visibleBounds("standalone.scene"))
    }

    fun `group press uses liquid expansion while material hit targets and profile anchor stay fixed`() {
        var clicks = 0
        val trigger = GlassMenuTriggerState()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.background(Color.Red).testTag("host")) {
                    GlassActionGroup(GlassSettings(enabled = true, quality = GlassQuality.Performance, film = 1f),
                        GlassArea.Header, trailingTrigger = trigger) {
                        GlassActionGroupItem({ clicks++ }, Modifier.testTag("action"), menuTrigger = trigger) {
                            Box(Modifier.size(20.dp).background(Color.Blue).testTag("glyph"))
                        }
                        GlassActionGroupItem({}) { }
                    }
                }
            }
        }
        val action = compose.onNodeWithTag("action")
        val glyph = compose.onNodeWithTag("glyph", useUnmergedTree = true)
        val bounds = action.fetchSemanticsNode().boundsInRoot
        val anchor = trigger.bounds
        val glyphBounds = glyph.fetchSemanticsNode().boundsInRoot
        val beforeImage = compose.onNodeWithTag("host").captureToImage()
        val before = beforeImage.toPixelMap()
        val restingInk = blueGlyphBounds(beforeImage)
        action.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(160)
        assertEquals(bounds, action.fetchSemanticsNode().boundsInRoot)
        assertEquals(anchor, trigger.bounds)
        assertEquals("Draw-only expansion preserves the source glyph anchor", glyphBounds, glyph.fetchSemanticsNode().boundsInRoot)
        val heldImage = compose.onNodeWithTag("host").captureToImage()
        val heldInk = blueGlyphBounds(heldImage)
        assertTrue("Liquid feedback expands the rendered glyph", heldInk.width > restingInk.width)
        assertTrue("Liquid feedback expands the rendered glyph vertically", heldInk.height > restingInk.height)
        val held = heldImage.toPixelMap()
        assertEquals(before[before.width * 3 / 4, before.height / 2], held[held.width * 3 / 4, held.height / 2])
        action.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1600)
        compose.runOnIdle { assertEquals(1, clicks) }
        assertEquals(glyphBounds, glyph.fetchSemanticsNode().boundsInRoot)
        assertEquals("Released pixels return to the resting glyph", restingInk,
            blueGlyphBounds(compose.onNodeWithTag("host").captureToImage()))

        action.performTouchInput { down(center); moveTo(center + Offset(200f, 0f)); up() }
        compose.mainClock.advanceTimeBy(1600)
        compose.runOnIdle { assertEquals(1, clicks) }
        assertEquals(glyphBounds, glyph.fetchSemanticsNode().boundsInRoot)
        assertEquals(bounds, action.fetchSemanticsNode().boundsInRoot)
        assertEquals(anchor, trigger.bounds)

        action.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(64)
        assertEquals("A completed tap cannot queue a delayed press flash", glyphBounds, glyph.fetchSemanticsNode().boundsInRoot)
        assertEquals("A completed tap cannot queue delayed visual expansion", restingInk,
            blueGlyphBounds(compose.onNodeWithTag("host").captureToImage()))
        compose.mainClock.advanceTimeBy(1600)
        compose.runOnIdle { assertEquals(2, clicks) }
        assertEquals(glyphBounds, glyph.fetchSemanticsNode().boundsInRoot)
    }

    fun `transferred profile removes trailing material without moving its source anchor`() =
        glassProfileTransferScenarios.`transferred profile removes trailing material without moving its source anchor`()

    fun `single profile transfers its whole surface and returns without a phantom neighbor`() =
        glassProfileTransferScenarios.`single profile transfers its whole surface and returns without a phantom neighbor`()

    fun `returning profile elastically reforms the drawn pane while anchors stay fixed`() =
        glassProfileTransferScenarios.`returning profile elastically reforms the drawn pane while anchors stay fixed`()

    fun `reopening cancels the neck and reduced motion returns directly to the full capsule`() =
        glassProfileTransferScenarios.`reopening cancels the neck and reduced motion returns directly to the full capsule`()

    fun assertHeaderNeighborMotion(native: Boolean) {
        val trigger = GlassMenuTriggerState()
        val owner = Any()
        var searchX = 0f
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.size(300.dp, 80.dp), contentAlignment = Alignment.TopEnd) {
                    GlassActionGroup(GlassSettings(enabled = false), GlassArea.Header,
                        trailingTrigger = trigger, menuActionCount = 2, menuTriggerIndex = 1,
                        drawSurface = !native) {
                        if (native) {
                            GlassActionGroupNativeItem(0) {
                                Box(Modifier.size(48.dp).onGloballyPositioned { searchX = it.positionInRoot().x })
                            }
                            GlassActionGroupNativeItem(1) {
                                GlassMenuTrigger(trigger, RectangleShape) { Box(Modifier.size(48.dp)) }
                            }
                        } else {
                            GlassActionGroupItem({}, groupIndex = 0) {
                                Box(Modifier.size(20.dp).onGloballyPositioned { searchX = it.positionInRoot().x })
                            }
                            GlassActionGroupItem({}, menuTrigger = trigger, groupIndex = 1) { }
                        }
                    }
                }
            }
        }
        val source = trigger.bounds
        val rest = searchX
        compose.runOnIdle {
            trigger.claim(owner)
            trigger.updateMenuBounds(owner, Rect(source.left - source.width * 2f, source.top, source.right, source.bottom))
        }
        val samples = mutableListOf(rest)
        repeat(40) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            samples += searchX
            assertEquals(source, trigger.bounds)
        }
        assertTrue("glyph must nudge with the neighboring hit target: rest=$rest now=$searchX source=$source", searchX < rest - 1f)
        val displaced = searchX
        compose.runOnIdle { trigger.release(owner) }
        compose.waitForIdle()
        assertEquals("ownership release itself cannot relocate the search", displaced, searchX, 1f)
        repeat(8) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            samples += searchX
            assertEquals(source, trigger.bounds)
        }
        assertTrue(searchX > displaced && searchX < rest)
        assertTrue("header neighbor stays within a quarter cell of its resting position",
            rest - displaced <= source.width / 4f + 1f)
        compose.runOnIdle {
            trigger.claim(owner)
            trigger.updateMenuBounds(owner, Rect(source.left - source.width * 2f, source.top, source.right, source.bottom))
        }
        repeat(16) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            samples += searchX
            assertEquals(source, trigger.bounds)
        }
        samples.zipWithNext().forEach { (before, after) ->
            assertTrue("frame displacement must stay below half a cell: $before -> $after",
                kotlin.math.abs(after - before) < source.width / 2f)
        }
        compose.runOnIdle { trigger.release(owner) }
        compose.mainClock.advanceTimeBy(1600)
        compose.waitForIdle()
        assertEquals(rest, searchX, 1f)
    }

    fun assertMiddleNeighbors(native: Boolean, atRightEdge: Boolean = false) {
        val trigger = GlassMenuTriggerState()
        val owner = Any()
        val positions = FloatArray(3)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.fillMaxSize(), contentAlignment = if (atRightEdge) Alignment.TopEnd else Alignment.TopCenter) {
                    GlassActionGroup(GlassSettings(enabled = !native, quality = GlassQuality.Performance),
                        GlassArea.ActionButtons, trailingTrigger = trigger, menuActionCount = 3,
                        menuTriggerIndex = 1, drawSurface = !native) {
                        repeat(3) { index ->
                            val ink = Modifier.size(20.dp).onGloballyPositioned { positions[index] = it.positionInRoot().x }
                            if (native) GlassActionGroupNativeItem(index) {
                                if (index == 1) GlassMenuTrigger(trigger, RectangleShape) {
                                    androidx.compose.material3.IconButton(onClick = {}) { Box(ink) }
                                } else androidx.compose.material3.IconButton(onClick = {}) { Box(ink) }
                            } else GlassActionGroupItem({}, menuTrigger = trigger.takeIf { index == 1 }, groupIndex = index) {
                                Box(ink)
                            }
                        }
                    }
                }
            }
        }
        val rest = positions.toList()
        assertEquals("middle globe anchors the menu around its own center", .5f, trigger.menuAnchorFraction, 0f)
        val source = trigger.bounds
        compose.runOnIdle {
            trigger.claim(owner)
            trigger.updateMenuBounds(owner, Rect(source.left - source.width, source.top,
                source.right + source.width, source.bottom))
        }
        repeat(60) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            assertTrue("left neighbor only nudges, regardless of menu width",
                rest[0] - positions[0] in -1f..(source.width / 4f + 1f))
            assertTrue("right neighbor only nudges, regardless of menu width",
                positions[2] - rest[2] in -1f..(source.width / 4f + 1f))
        }
        assertTrue("left neighbor still moves slightly", positions[0] < rest[0] - 1f)
        if (atRightEdge) assertEquals("right edge must not push the final action offscreen", rest[2], positions[2], 1f)
        else assertTrue("right neighbor still moves slightly", positions[2] > rest[2] + 1f)
        assertEquals(source, trigger.bounds)
        val displaced = positions.toList()
        compose.runOnIdle { trigger.release(owner) }
        compose.waitForIdle()
        assertEquals(displaced, positions.toList())
        // The neighbors must finish returning promptly, rather than wait on an invisible spring tail.
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        rest.forEachIndexed { index, x -> assertEquals(x, positions[index], 1f) }
        assertEquals(source, trigger.bounds)
    }

    fun `vertical profile rejoins promptly without moving its source`() =
        glassProfileTransferScenarios.`vertical profile rejoins promptly without moving its source`()

    fun `vertical profile transfer clears only its middle cell`() =
        glassProfileTransferScenarios.`vertical profile transfer clears only its middle cell`()

    /** Measures actual ink rather than layout coordinates, which draw-only springs preserve. */
    private fun blueGlyphBounds(image: ImageBitmap): Rect {
        val pixels = image.toPixelMap()
        var left = pixels.width
        var top = pixels.height
        var right = -1
        var bottom = -1
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
            val color = pixels[x, y]
            if (color.blue > .8f && color.red < .4f && color.green < .4f) {
                left = minOf(left, x)
                top = minOf(top, y)
                right = maxOf(right, x)
                bottom = maxOf(bottom, y)
            }
        }
        assertTrue("The captured scene must contain the blue glyph", right >= left && bottom >= top)
        return Rect(left.toFloat(), top.toFloat(), (right + 1).toFloat(), (bottom + 1).toFloat())
    }

    @Composable fun AppearanceProvider(content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(24.dp)
        CompositionLocalProvider(LocalAppearance provides Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        ), content = content)
    }
}
