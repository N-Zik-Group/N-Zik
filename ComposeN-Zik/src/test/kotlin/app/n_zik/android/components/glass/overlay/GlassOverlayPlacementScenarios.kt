package app.n_zik.android.components.glass.overlay

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.material.glassResolutionScale
import app.n_zik.android.components.glass.material.glassSaturation
import app.n_zik.android.components.glass.menu.GlassMenuCloseEasing
import app.n_zik.android.components.glass.menu.GlassMenuOpenEasing
import app.n_zik.android.components.glass.menu.GlassMenuTriggerState
import app.n_zik.android.components.glass.menu.glassMenuContentAlpha
import app.n_zik.android.components.glass.menu.glassMenuFrame
import app.n_zik.android.components.glass.menu.glassMenuNeighborOffset
import app.n_zik.android.components.glass.menu.glassMenuReturnAnchor
import app.n_zik.android.components.glass.menu.glassMenuShape
import app.n_zik.android.components.glass.menu.glassMenuSourceAlpha
import app.n_zik.android.components.glass.menu.placeGlassMenu
import app.n_zik.android.ui.styling.BoundedCornerSize

internal object GlassOverlayPlacementScenarios {

    fun `middle trigger centers its menu while left rail trigger leaves a small gap`() {
        val window = IntSize(360, 640)
        val menu = IntSize(160, 200)
        val middle = placeGlassMenu(Rect(140f, 20f, 188f, 68f), menu, window, 8,
            anchorAligned = true, anchorFraction = .5f)
        assertEquals(IntOffset(84, 68), middle.offset)
        val left = placeGlassMenu(Rect(4f, 20f, 48f, 68f), menu, window, 8,
            anchorAligned = true, anchorFraction = 0f, anchorOffsetX = 48)
        assertEquals(IntOffset(52, 68), left.offset)
    }

    fun `menu follows Material start alignment and opens above when below cannot fit`() {
        val below = placeGlassMenu(Rect(280f, 20f, 328f, 68f), IntSize(244, 200), IntSize(360, 640), 48)
        assertEquals(84, below.offset.x)
        assertEquals(68, below.offset.y)
        assertEquals(0f, below.pivot.pivotFractionY, 0f)
        val above = placeGlassMenu(Rect(280f, 560f, 328f, 608f), IntSize(244, 200), IntSize(360, 640), 48)
        assertEquals(360, above.offset.y)
        assertEquals(1f, above.pivot.pivotFractionY, 0f)
        val left = placeGlassMenu(Rect(20f, 20f, 68f, 68f), IntSize(112, 64), IntSize(360, 640), 48)
        assertEquals(20, left.offset.x)
        val rtl = placeGlassMenu(Rect(160f, 20f, 208f, 68f), IntSize(112, 64), IntSize(360, 640), 48, LayoutDirection.Rtl)
        assertEquals(96, rtl.offset.x)
    }

    fun `placement margin does not shrink or clip a tall menu`() {
        val placement = placeGlassMenu(Rect(-20f, -10f, 28f, 38f), IntSize(320, 480), IntSize(320, 480), 48)
        assertEquals(0, placement.offset.x)
        assertEquals(0, placement.offset.y)
        val almostFull = placeGlassMenu(Rect(100f, 10f, 148f, 58f), IntSize(112, 420), IntSize(320, 480), 48)
        assertEquals(30, almostFull.offset.y)
        assertTrue(placement.pivot.pivotFractionX in 0f..1f)
        assertTrue(placement.pivot.pivotFractionY in 0f..1f)
    }

    fun `shared surface opens below or uses the available space above the trigger`() {
        val anchor = Rect(280f, 20f, 328f, 68f)
        val shared = placeGlassMenu(anchor, IntSize(153, 200), IntSize(360, 640), 48, anchorAligned = true)
        assertEquals(175, shared.offset.x)
        assertEquals(68, shared.offset.y)
        val lowerAnchor = Rect(280f, 530f, 328f, 578f)
        val above = placeGlassMenu(lowerAnchor, IntSize(153, 200), IntSize(360, 640), 48, anchorAligned = true)
        assertEquals(330, above.offset.y)
        val constrained = placeGlassMenu(anchor, IntSize(153, 640), IntSize(360, 640), 48, anchorAligned = true)
        assertEquals(0, constrained.offset.y)
    }

    fun `surface deforms between trigger and menu with coordinated refraction`() {
        val anchor = Rect(280f, 20f, 328f, 68f)
        val target = Rect(176f, 68f, 328f, 500f)
        val closed = glassMenuFrame(anchor, target, 0f)
        val halfway = glassMenuFrame(anchor, target, .5f)
        val open = glassMenuFrame(anchor, target, 1f)
        assertEquals(anchor, closed.bounds)
        assertEquals(target, open.bounds)
        val widthFraction = (halfway.bounds.width - anchor.width) / (target.width - anchor.width)
        val heightFraction = (halfway.bounds.height - anchor.height) / (target.height - anchor.height)
        assertTrue("width leads height so the bubble does not become a rigid column", widthFraction > heightFraction)
        assertTrue(halfway.refractionPulse > closed.refractionPulse)
        assertEquals(0f, open.refractionPulse, .0001f)
        val settling = glassMenuFrame(anchor, target, 1.02f)
        assertTrue(settling.bounds.width > open.bounds.width)
        assertTrue(settling.bounds.height > open.bounds.height)
        assertEquals(0f, glassMenuContentAlpha(.45f), 0f)
        assertEquals(0f, glassMenuSourceAlpha(.5f), 0f)
        assertEquals(1f, glassMenuContentAlpha(1f), 0f)
        assertEquals(1f, glassMenuSourceAlpha(0f), 0f)
    }

    fun `closing pane returns to relocated sidebar trigger without moving its open target`() {
        val trigger = GlassMenuTriggerState()
        val initial = Rect(280f, 20f, 328f, 68f)
        val relocated = Rect(280f, 100f, 328f, 148f)
        trigger.bounds = initial
        val entry = GlassMenuEntry(Any(), initial, GlassSettings(), {}, {}, trigger = trigger, shape = RectangleShape)
        val menuSize = IntSize(153, 300)
        val window = IntSize(360, 640)
        val placement = placeGlassMenu(entry.anchor, menuSize, window, 48, anchorAligned = true)
        val target = Rect(placement.offset.x.toFloat(), placement.offset.y.toFloat(),
            (placement.offset.x + menuSize.width).toFloat(), (placement.offset.y + menuSize.height).toFloat())
        trigger.bounds = relocated
        assertEquals(initial, glassMenuReturnAnchor(entry))
        val closingAnchor = glassMenuReturnAnchor(entry.copy(visible = false))
        assertEquals(relocated, closingAnchor)
        assertEquals(target, glassMenuFrame(closingAnchor, target, 1f, window).bounds)
        assertEquals(relocated, glassMenuFrame(closingAnchor, target, 0f, window).bounds)
        assertEquals(placement, placeGlassMenu(entry.anchor, menuSize, window, 48, anchorAligned = true))
        trigger.bounds = Rect.Zero
        assertEquals(initial, glassMenuReturnAnchor(entry.copy(visible = false)))
    }

    fun `spatial arc shifts aligned corners independently of size and stays inside viewport`() {
        val anchor = Rect(280f, 20f, 328f, 68f)
        val target = Rect(175f, 20f, 328f, 400f)
        val viewport = IntSize(360, 640)
        val middle = glassMenuFrame(anchor, target, .5f, viewport).bounds
        assertTrue("the right edge sways left instead of remaining pinned", middle.right < anchor.right)
        assertTrue("the top edge follows the downwards arc", middle.top > anchor.top)
        assertTrue(middle.width > (anchor.width + target.width) / 2)
        assertTrue(middle.height < (anchor.height + target.height) / 2)
        assertEquals(anchor, glassMenuFrame(anchor, target, 0f, viewport).bounds)
        assertEquals(target, glassMenuFrame(anchor, target, 1f, viewport).bounds)
        val edgeTarget = Rect(0f, 0f, 360f, 640f)
        listOf(-.02f, 0f, .1f, .5f, .9f, 1f, 1.02f).forEach { progress ->
            val bounds = glassMenuFrame(anchor, edgeTarget, progress, viewport).bounds
            assertTrue(bounds.left >= 0f && bounds.top >= 0f)
            assertTrue(bounds.right <= viewport.width && bounds.bottom <= viewport.height)
        }
    }

    fun `motion eases into the bubble and settles before handing the source back`() {
        listOf(GlassMenuOpenEasing, GlassMenuCloseEasing).forEach { easing ->
            assertEquals(0f, easing.transform(0f), 0f)
            assertEquals(1f, easing.transform(1f), 0f)
            val start = easing.transform(.1f) - easing.transform(0f)
            val expansion = easing.transform(.4f) - easing.transform(.3f)
            val settle = kotlin.math.abs(easing.transform(1f) - easing.transform(.9f))
            assertTrue("the initial bubble accelerates gradually", start < expansion)
            assertTrue("arrival has a soft settling tail", settle < expansion / 4f)
        }
        assertEquals(0f, glassMenuSourceAlpha(.2f), 0f)
        assertEquals(0f, glassMenuContentAlpha(.2f), 0f)
        assertTrue(glassMenuSourceAlpha(.1f) > 0f)
    }

    fun `source remains visible until the measured overlay can take ownership of its pixels`() {
        val trigger = GlassMenuTriggerState()
        val host = GlassMenuHostState()
        val id = Any()
        trigger.bounds = Rect(280f, 80f, 328f, 128f)
        host.show(GlassMenuEntry(id, trigger.bounds, GlassSettings(), {}, {}, trigger = trigger, shape = RectangleShape))
        assertFalse("claiming an unmeasured overlay must not blank the source", trigger.isTransferred)
        trigger.updateMenuBounds(id, trigger.bounds)
        assertTrue(trigger.isTransferred)
        host.hide(id)
        assertTrue("closing keeps one owner until the bubble has returned", trigger.isTransferred)
        host.clear(id)
        assertFalse(trigger.isTransferred)
        assertNull(trigger.menuBounds)
    }

    fun `neighbor pull follows only its owner and survives close reopen until released`() {
        val host = GlassMenuHostState()
        val trigger = GlassMenuTriggerState()
        val id = Any()
        val neighbor = Rect(220f, 20f, 268f, 68f)
        trigger.bounds = Rect(280f, 20f, 328f, 68f)
        val entry = GlassMenuEntry(id, trigger.bounds, GlassSettings(), {}, {}, trigger = trigger, shape = RectangleShape)
        host.show(entry)
        val frame = glassMenuFrame(trigger.bounds, Rect(175f, 20f, 328f, 400f), .5f).bounds
        trigger.updateMenuBounds(id, frame)
        val displacement = glassMenuNeighborOffset(neighbor, trigger.bounds, trigger.menuBounds)
        assertTrue(displacement < 0)
        host.hide(id)
        host.show(entry)
        trigger.updateMenuBounds(Any(), Rect.Zero)
        assertEquals(displacement, glassMenuNeighborOffset(neighbor, trigger.bounds, trigger.menuBounds))
        host.remove(id)
        trigger.updateMenuBounds(id, frame)
        assertEquals(0, glassMenuNeighborOffset(neighbor, trigger.bounds, trigger.menuBounds))
        assertEquals(-220, glassMenuNeighborOffset(neighbor, trigger.bounds, Rect(-100f, 20f, 328f, 400f)))
    }

    fun `menu morph follows zero small and large user corners with native dimension limits`() {
        val density = Density(2f)
        val sourceSize = Size(96f, 96f)
        val targetSize = Size(400f, 600f)
        listOf(0f, 8f, 96f).forEach { radiusDp ->
            val source = RoundedCornerShape(BoundedCornerSize(radiusDp.dp, .5f))
            val target = RoundedCornerShape(BoundedCornerSize(radiusDp.dp, .4f))
            assertSame(source, glassMenuShape(source, target, sourceSize, targetSize, 0f, density))
            assertSame(target, glassMenuShape(source, target, sourceSize, targetSize, 1f, density))
            val middle = glassMenuShape(source, target, sourceSize, targetSize, .5f, density) as RoundedCornerShape
            val expectedSource = minOf(radiusDp * 2f, 48f)
            val expectedTarget = minOf(radiusDp * 2f, 160f)
            val middleSize = Size(248f, 348f)
            listOf(middle.topStart, middle.topEnd, middle.bottomEnd, middle.bottomStart).forEach { corner ->
                assertEquals((expectedSource + expectedTarget) / 2, corner.toPx(middleSize, density), .001f)
            }
        }
        val source = RoundedCornerShape(topStart = 4.dp, topEnd = 8.dp, bottomEnd = 12.dp, bottomStart = 16.dp)
        val target = RoundedCornerShape(topStart = 20.dp, topEnd = 24.dp, bottomEnd = 28.dp, bottomStart = 32.dp)
        val middle = glassMenuShape(source, target, sourceSize, targetSize, .5f, Density(1f)) as RoundedCornerShape
        listOf(middle.topStart, middle.topEnd, middle.bottomEnd, middle.bottomStart).forEachIndexed { index, corner ->
            assertEquals(12f + index * 4f, corner.toPx(Size(248f, 348f), Density(1f)), .001f)
        }
    }

    fun `exit completion cannot clear a newly opened menu or a later exit of the same menu`() {
        val host = GlassMenuHostState()
        val old = Any()
        val newer = Any()
        fun entry(id: Any) = GlassMenuEntry(id, Rect.Zero, GlassSettings(), {}, {}, shape = RectangleShape)
        host.show(entry(old))
        host.hide(old)
        val oldGeneration = host.exitGeneration
        assertFalse(requireNotNull(host.entry).visible)
        host.show(entry(newer))
        host.clear(old, oldGeneration)
        assertEquals(newer, host.entry?.id)
        host.hide(newer)
        host.clear(newer)
        assertNull(host.entry)
        host.show(entry(old))
        host.hide(old)
        host.show(entry(old))
        host.hide(old)
        host.clear(old, oldGeneration)
        assertFalse(requireNotNull(host.entry).visible)
        host.clear(old)
        assertNull(host.entry)
    }

    fun `menu starts at source bounds even when safe viewport excludes its edges`() {
        val anchor = Rect(-8f, -12f, 40f, 36f)
        val target = Rect(0f, 36f, 148f, 228f)
        assertEquals(anchor, glassMenuFrame(anchor, target, 0f, IntSize(320, 400)).bounds)
    }

    fun `Square sampled image saturation and resolution mappings are exact`() {
        assertEquals(1.6f, glassSaturation(1.2f), 0f)
        assertEquals(1f, glassSaturation(0f), 0f)
        assertEquals(2f, glassSaturation(2f), 0f)
        assertEquals(.825f, glassResolutionScale(2f), .0001f)
        assertEquals(.3f, glassResolutionScale(24f), .0001f)
        assertEquals(1f, glassResolutionScale(0f), 0f)
    }
}
