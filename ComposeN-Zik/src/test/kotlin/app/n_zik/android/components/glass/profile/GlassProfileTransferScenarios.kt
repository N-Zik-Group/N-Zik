package app.n_zik.android.components.glass.profile

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.robolectric.RuntimeEnvironment
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.actions.GlassActionGroup
import app.n_zik.android.components.glass.actions.GlassActionGroupItem
import app.n_zik.android.components.glass.actions.GlassActionNeighborScenarios
import app.n_zik.android.components.glass.actions.GlassVerticalActionGroup
import app.n_zik.android.components.glass.actions.glassActionGroupSurfaceWidth
import app.n_zik.android.components.glass.menu.GlassMenuTriggerState
import app.n_zik.android.components.glass.menu.glassMenuNeighbor

internal class GlassProfileTransferScenarios(
    private val compose: ComposeContentTestRule,
    private val neighbors: GlassActionNeighborScenarios,
) {

    fun `transferred profile removes trailing material without moving its source anchor`() {
        val trigger = GlassMenuTriggerState()
        val owner = Any()
        var searchClicks = 0
        compose.setContent {
            neighbors.AppearanceProvider {
                Box(Modifier.background(Color.Red).testTag("host")) {
                    GlassActionGroup(GlassSettings(enabled = true, quality = GlassQuality.Performance, film = 1f),
                        GlassArea.Header, trailingTrigger = trigger) {
                        GlassActionGroupItem({ searchClicks++ }, Modifier.glassMenuNeighbor(trigger).testTag("search")) { }
                        GlassActionGroupItem({}, menuTrigger = trigger) { }
                    }
                }
            }
        }
        val before = compose.onNodeWithTag("host").captureToImage().toPixelMap()
        assertNotEquals(Color.Red, before[before.width * 3 / 4, before.height / 2])
        var bounds = Rect.Zero
        compose.runOnIdle {
            bounds = trigger.bounds
            assertNotNull(trigger.content)
            trigger.claim(owner)
            trigger.updateMenuBounds(owner, bounds)
        }
        val after = compose.onNodeWithTag("host").captureToImage().toPixelMap()
        assertEquals(Color.Red, after[after.width * 3 / 4, after.height / 2])
        compose.runOnIdle { assertEquals(bounds, trigger.bounds) }
        compose.onNodeWithTag("search").performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, searchClicks); trigger.release(owner) }
        val restored = compose.onNodeWithTag("host").captureToImage().toPixelMap()
        assertNotEquals(Color.Red, restored[restored.width * 3 / 4, restored.height / 2])
    }

    fun `single profile transfers its whole surface and returns without a phantom neighbor`() {
        val trigger = GlassMenuTriggerState()
        val owner = Any()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            neighbors.AppearanceProvider {
                Box(Modifier.background(Color.Red).testTag("single.host")) {
                    GlassActionGroup(
                        GlassSettings(enabled = true, quality = GlassQuality.Performance, film = 1f),
                        GlassArea.Header, trailingTrigger = trigger, menuActionCount = 1, menuTriggerIndex = 0,
                    ) {
                        GlassActionGroupItem({}, menuTrigger = trigger) {
                            Box(Modifier.size(20.dp).background(Color.Blue))
                        }
                    }
                }
            }
        }
        val host = compose.onNodeWithTag("single.host")
        host.assertWidthIsEqualTo(44.dp).assertHeightIsEqualTo(40.dp)
        val anchor = trigger.bounds
        val resting = host.captureToImage().toPixelMap()
        assertNotEquals(Color.Red, resting[resting.width / 8, resting.height / 2])
        compose.runOnIdle { trigger.claim(owner) }
        compose.mainClock.advanceTimeByFrame()
        val unmeasured = host.captureToImage().toPixelMap()
        assertEquals(Color.Blue, unmeasured[unmeasured.width / 2, unmeasured.height / 2])

        repeat(2) {
            compose.runOnIdle {
                trigger.claim(owner)
                trigger.updateMenuBounds(owner, anchor)
                Snapshot.sendApplyNotifications()
            }
            compose.mainClock.advanceTimeByFrame()
            val transferred = host.captureToImage().toPixelMap()
            assertTrue("no material or avatar remains behind the single-source menu",
                (0 until transferred.height).all { y ->
                    (0 until transferred.width).all { x -> transferred[x, y] == Color.Red }
                })
            compose.runOnIdle {
                assertEquals(anchor, trigger.bounds)
                trigger.release(owner)
                Snapshot.sendApplyNotifications()
            }
            compose.mainClock.advanceTimeByFrame()
            val restored = host.captureToImage().toPixelMap()
            assertEquals(resting[resting.width / 8, resting.height / 2],
                restored[restored.width / 8, restored.height / 2])
            assertEquals(Color.Blue, restored[restored.width / 2, restored.height / 2])
            assertEquals(anchor, trigger.bounds)
            host.assertWidthIsEqualTo(44.dp).assertHeightIsEqualTo(40.dp)
        }
    }

    fun `returning profile elastically reforms the drawn pane while anchors stay fixed`() {
        val trigger = GlassMenuTriggerState()
        val owner = Any()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            neighbors.AppearanceProvider {
                Box(Modifier.background(Color.Red).testTag("host")) {
                    GlassActionGroup(GlassSettings(enabled = true, quality = GlassQuality.Performance, film = 1f),
                        GlassArea.Header, trailingTrigger = trigger) {
                        GlassActionGroupItem({}, Modifier.glassMenuNeighbor(trigger).testTag("search")) { }
                        GlassActionGroupItem({}, menuTrigger = trigger) { }
                    }
                }
            }
        }
        val anchor = trigger.bounds
        val groupBounds = compose.onNodeWithTag("host").fetchSemanticsNode().boundsInRoot
        compose.runOnIdle {
            trigger.claim(owner); trigger.updateMenuBounds(owner, anchor); Snapshot.sendApplyNotifications()
        }
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        compose.runOnIdle { trigger.release(owner); Snapshot.sendApplyNotifications() }
        repeat(2) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        val prefix = compose.onNodeWithTag("host").captureToImage().toPixelMap()
        assertNotEquals("returning profile already rests on its own surface", Color.Red, prefix[prefix.width * 3 / 4, prefix.height / 2])
        repeat(2) {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        val neck = compose.onNodeWithTag("host").captureToImage().toPixelMap()
        assertEquals(Color.Red, neck[neck.width / 2, neck.height / 6])
        assertNotEquals(Color.Red, neck[neck.width / 2, neck.height / 2])
        compose.mainClock.advanceTimeBy(160)
        val expanding = compose.onNodeWithTag("host").captureToImage().toPixelMap()
        assertNotEquals(Color.Red, expanding[expanding.width * 3 / 4, expanding.height / 2])
        compose.runOnIdle { assertEquals(anchor, trigger.bounds) }
        assertEquals(groupBounds, compose.onNodeWithTag("host").fetchSemanticsNode().boundsInRoot)
        compose.mainClock.advanceTimeBy(1600)
        assertEquals(anchor, trigger.bounds)
        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach {
            assertEquals(92, glassActionGroupSurfaceWidth(92, 46, it, false))
        }
        assertEquals(46, glassActionGroupSurfaceWidth(92, 46, 1.2f, true))
    }

    fun `reopening cancels the neck and reduced motion returns directly to the full capsule`() {
        val trigger = GlassMenuTriggerState()
        val owner = Any()
        var renderedTransfer = false
        val resolver = RuntimeEnvironment.getApplication().contentResolver
        val oldScale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        compose.mainClock.autoAdvance = false
        try {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            compose.setContent {
                neighbors.AppearanceProvider {
                    val transfer = trigger.isTransferred
                    SideEffect { renderedTransfer = transfer }
                    Box(Modifier.background(Color.Red).testTag("host")) {
                        GlassActionGroup(GlassSettings(enabled = true, quality = GlassQuality.Performance, film = 1f),
                            GlassArea.Header, trailingTrigger = trigger) {
                            GlassActionGroupItem({}, Modifier.testTag("search")) {
                                Box(Modifier.size(20.dp).testTag("reduced.glyph"))
                            }
                            GlassActionGroupItem({}, menuTrigger = trigger) { }
                        }
                    }
                }
            }
            val anchor = trigger.bounds
            val hitbox = compose.onNodeWithTag("search").fetchSemanticsNode().boundsInRoot
            compose.runOnIdle { trigger.claim(owner); trigger.updateMenuBounds(owner, anchor) }
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            assertTrue("first transfer must be composed before its release", renderedTransfer)
            compose.runOnIdle { trigger.release(owner); Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeBy(160)
            compose.waitForIdle()
            assertTrue("return must be composed before reopening", !renderedTransfer)
            compose.runOnIdle {
                trigger.claim(owner)
                trigger.updateMenuBounds(owner, anchor)
                Snapshot.sendApplyNotifications()
            }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            assertTrue("reopening must transfer the source before measuring its pane", renderedTransfer)
            assertEquals(anchor, trigger.bounds)
            assertEquals(anchor, trigger.menuBounds)
            val transferred = compose.onNodeWithTag("host").captureToImage().toPixelMap()
            val centerLine = (0 until transferred.width).map { x ->
                if (transferred[x, transferred.height / 2] == Color.Red) '.' else '#'
            }.joinToString("")
            assertEquals("reopened pane: transferred=$renderedTransfer source=${trigger.bounds} menu=${trigger.menuBounds} center=$centerLine",
                Color.Red, transferred[transferred.width * 3 / 4, transferred.height / 2])
            compose.runOnIdle {
                Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
                trigger.release(owner)
            }
            repeat(2) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
            val settled = compose.onNodeWithTag("host").captureToImage().toPixelMap()
            assertNotEquals(Color.Red, settled[settled.width / 2, settled.height / 6])
            assertNotEquals(Color.Red, settled[settled.width * 3 / 4, settled.height / 2])
            assertEquals(anchor, trigger.bounds)
            assertEquals(hitbox, compose.onNodeWithTag("search").fetchSemanticsNode().boundsInRoot)
            val glyph = compose.onNodeWithTag("reduced.glyph", useUnmergedTree = true)
            val restingGlyph = glyph.fetchSemanticsNode().boundsInRoot
            compose.onNodeWithTag("search").performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(160)
            assertEquals(restingGlyph, glyph.fetchSemanticsNode().boundsInRoot)
            compose.onNodeWithTag("search").performTouchInput { up() }
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, oldScale)
        }
    }

    fun `vertical profile rejoins promptly without moving its source`() {
        val trigger = GlassMenuTriggerState()
        val owner = Any()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            neighbors.AppearanceProvider {
                Box(Modifier.background(Color.Red).testTag("vertical.return")) {
                    GlassVerticalActionGroup(
                        GlassSettings(enabled = true, quality = GlassQuality.Performance, film = 1f),
                        GlassArea.Header, trailingTrigger = trigger,
                    ) {
                        GlassActionGroupItem({}) { }
                        GlassActionGroupItem({}, menuTrigger = trigger) { }
                    }
                }
            }
        }
        val node = compose.onNodeWithTag("vertical.return")
        val rest = node.captureToImage().toPixelMap()
        val source = trigger.bounds
        compose.runOnIdle {
            trigger.claim(owner); trigger.updateMenuBounds(owner, source); Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()
        val open = node.captureToImage().toPixelMap()
        assertEquals(Color.Red, open[open.width / 2, open.height * 3 / 4])
        compose.runOnIdle { trigger.release(owner); Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(240)
        compose.waitForIdle()
        val closed = node.captureToImage().toPixelMap()
        assertEquals(source, trigger.bounds)
        for (y in 1 until rest.height - 1) {
            assertEquals("vertical join must have settled within 240ms",
                rest[rest.width / 2, y], closed[closed.width / 2, y])
        }
    }

    fun `vertical profile transfer clears only its middle cell`() {
        val trigger = GlassMenuTriggerState()
        val owner = Any()
        compose.setContent {
            neighbors.AppearanceProvider {
                val middleOffset = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.roundToPx() }
                Box(Modifier.background(Color.Red).testTag("vertical.middle")) {
                    GlassVerticalActionGroup(
                        GlassSettings(enabled = true, quality = GlassQuality.Performance, film = 1f),
                        GlassArea.Header, trailingTrigger = trigger, actionCount = 3, triggerOffsetPx = middleOffset,
                    ) {
                        GlassActionGroupItem({}) { }
                        GlassActionGroupItem({}, menuTrigger = trigger) { }
                        GlassActionGroupItem({}) { }
                    }
                }
            }
        }
        val node = compose.onNodeWithTag("vertical.middle")
        val rest = node.captureToImage().toPixelMap()
        compose.runOnIdle {
            trigger.claim(owner)
            trigger.updateMenuBounds(owner, trigger.bounds)
            Snapshot.sendApplyNotifications()
        }
        val open = node.captureToImage().toPixelMap()
        val x = open.width / 2
        assertEquals(Color.Red, open[x, open.height / 2])
        for (y in listOf(open.height / 6, open.height * 5 / 6)) {
            assertTrue("Adjacent profile actions retain their backgrounds", open[x, y] != Color.Red)
            assertEquals(rest[x, y], open[x, y])
        }
    }
}
