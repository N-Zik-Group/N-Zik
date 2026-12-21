package app.n_zik.android.feature.player.components.actions

import kotlinx.coroutines.flow.map

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.backdrop.Backdrop

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PlayerGlassActionSpacingScenarios(
    private val compose: ComposeContentTestRule,
    private val settings: GlassSettings,
) {

    private val playerGlassToolbarCapacityScenarios by lazy {
        PlayerGlassToolbarCapacityScenarios(compose, settings)
    }

    fun `changing action releases and restores its slot progressively`() {
        val visibility = MutableTransitionState(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Row {
                PlayerChangingAction(visibility, motionAllowed = true) {
                    Box(Modifier.size(40.dp).background(Color.White))
                }
                Box(Modifier.size(24.dp).testTag("neighbor"))
            }
        }
        fun neighborLeft() =
            compose.onNodeWithTag("neighbor").fetchSemanticsNode().boundsInRoot.left

        fun advanceFrames(count: Int) {
            repeat(count) {
                compose.runOnIdle { Snapshot.sendApplyNotifications() }
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
            }
        }

        val expanded = neighborLeft()
        compose.runOnIdle { visibility.targetState = false }
        advanceFrames(6)
        assertEquals("Reserve the slot throughout the outgoing fade", expanded, neighborLeft(), 0f)
        advanceFrames(13)
        val closing = neighborLeft()
        advanceFrames(15)
        val collapsed = neighborLeft()
        assertTrue("Closing: $expanded -> $closing -> $collapsed", closing > collapsed && closing < expanded)

        compose.runOnIdle { visibility.targetState = true }
        advanceFrames(6)
        val opening = neighborLeft()
        advanceFrames(15)
        assertTrue("Opening: $collapsed -> $opening -> $expanded", opening > collapsed && opening < expanded)
        assertEquals(expanded, neighborLeft(), 1f)
    }

    fun `both player bars wait for artwork and animate only the latest available actions together`() {
        val artworkRunning = mutableStateOf(false)
        val target = mutableStateOf(listOf("video", "download"))
        var clicks = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Column {
                for (atTop in listOf(true, false)) {
                    val actions = target.value.map { id ->
                        PlayerActionSlot(id) {
                            Box(Modifier.size(32.dp).background(Color.White)
                                .clickable(enabled = LocalPlayerActionAvailable.current) { clicks++ }
                                .testTag("$atTop.$id"))
                        }
                    }
                    val slots = rememberPlayerActionSlots(actions, artworkRunning.value, atTop)
                    Row(Modifier.background(Color.Black).testTag("row.$atTop")) {
                        slots.forEach { slot -> key(slot.id) { slot.content() } }
                        Box(Modifier.size(16.dp).testTag("end.$atTop"))
                    }
                }
            }
        }

        fun frames(count: Int) = repeat(count) {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        fun width(atTop: Boolean) = compose.onNodeWithTag("end.$atTop").fetchSemanticsNode().boundsInRoot.left
        val initial = width(true)
        compose.onNodeWithTag("true.video").performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, clicks) }
        compose.runOnIdle {
            artworkRunning.value = true
            target.value = listOf("intermediate")
        }
        frames(20)
        assertEquals(initial, width(true), 0f)
        assertEquals(initial, width(false), 0f)
        compose.onNodeWithTag("true.video").assertDoesNotExist()
        compose.onNodeWithTag("false.intermediate").assertDoesNotExist()
        compose.onNodeWithTag("row.true").performTouchInput { click(Offset(4f, 4f)) }
        compose.runOnIdle { assertEquals(1, clicks) }
        compose.runOnIdle { target.value = emptyList() }
        frames(1)
        compose.runOnIdle { artworkRunning.value = false }
        frames(6)
        assertEquals(initial, width(true), 0f)
        assertEquals(initial, width(false), 0f)
        val top = compose.onNodeWithTag("row.true").captureToImage().toPixelMap()
        val bottom = compose.onNodeWithTag("row.false").captureToImage().toPixelMap()
        assertTrue("Both top actions fade in place", top[4, 4].red in 0.01f..0.99f)
        assertEquals(top[4, 4].red, top[(initial / 2).toInt() + 4, 4].red, 0.01f)
        assertEquals("Both bars use the same outgoing fade", top[4, 4].red, bottom[4, 4].red, .01f)
        frames(25)
        assertEquals(0f, width(true), 0f)
        assertEquals(0f, width(false), 0f)
        compose.runOnIdle {
            artworkRunning.value = true
            target.value = listOf("intermediate")
        }
        frames(20)
        assertEquals(0f, width(false), 0f)
        compose.runOnIdle {
            target.value = listOf("video", "download")
            artworkRunning.value = false
        }
        frames(6)
        assertEquals(initial, width(true), 0f)
        assertTrue(width(false) in 1f..<initial)
        val opening = compose.onNodeWithTag("row.false").captureToImage().toPixelMap()
        assertEquals("The bottom row makes room before the icon appears", 0f, opening[4, 4].red, .01f)
        frames(25)
        assertEquals(initial, width(false), 0f)
        compose.onNodeWithTag("false.intermediate").assertDoesNotExist()
    }

    fun `bottom toolbar neighbors travel with the selector width and stop when it settles`() {
        val showSelector = mutableStateOf(false)
        var clicks = 0
        val modes = listOf(false to true, true to true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Column(Modifier.width(350.dp)) {
                    for ((glass, evenly) in modes) {
                        val actions = listOf("first", "selector", "neighbor", "menu").mapNotNull { id ->
                            if (id == "selector") {
                                if (showSelector.value) PlayerActionSlot(id, 40.dp, spansTwoCells = true) {
                                    Box(Modifier.size(96.dp, 40.dp))
                                } else null
                            } else PlayerActionSlot(id) {
                                PlayerActionIcon(R.drawable.play, Color.White, { clicks++ },
                                    Modifier.size(24.dp).testTag("neighbor.$glass.$evenly.$id"))
                            }
                        }
                        PlayerActionToolbar(rememberPlayerActionSlots(actions, false, atTop = false),
                            settings = settings.copy(enabled = glass), horizontalInsets = WindowInsets(0.dp), landscape = false)
                    }
                }
            }
        }
        fun centers() = modes.map { (glass, evenly) ->
            compose.onNodeWithTag("neighbor.$glass.$evenly.neighbor", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.center.x
        }
        fun frame() {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        val initial = centers()
        for (visible in listOf(true, false)) {
            val positions = mutableListOf(centers())
            compose.runOnIdle { showSelector.value = visible }
            repeat(30) {
                frame()
                positions.add(centers())
            }
            for (index in modes.indices) {
                val travel = positions.map { it[index] }
                val distance = kotlin.math.abs(travel.last() - travel.first())
                assertTrue("Neighbor must move in ${modes[index]}: $travel", distance > 5f)
                assertTrue("A gap must not jump a frame in ${modes[index]}: $travel",
                    travel.zipWithNext().all { (from, to) -> kotlin.math.abs(to - from) <= distance * .35f + 1f })
                val settledFrame = if (visible) 16 else 28
                assertEquals("No trailing spring in ${modes[index]}: $travel", travel.last(), travel[settledFrame], 1f)
                if (!visible) assertEquals(initial[index], travel.last(), 1f)
            }
        }
        for ((glass, evenly) in modes) {
            compose.onNodeWithTag("neighbor.$glass.$evenly.neighbor", useUnmergedTree = true).performTouchInput { click() }
        }
        compose.runOnIdle { assertEquals(modes.size, clicks) }
    }

    fun `only a selector on a rendered toolbar receives the toolbar glass plate`() {
        val showCompanion = mutableStateOf(true)
        val useGlass = mutableStateOf(true)
        var selectorBackdrop: Backdrop? = null
        var siblingBackdrop: Backdrop? = null
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider(RoundedCornerShape(12.dp)) {
                PlayerActionToolbar(
                    actions = buildList {
                        add(PlayerActionSlot("audioVideo", spansTwoCells = true) {
                            val backdrop = LocalPlayerActionToolbarBackdrop.current
                            SideEffect { selectorBackdrop = backdrop }
                            Box(Modifier.size(96.dp, 44.dp))
                        })
                        if (showCompanion.value) add(PlayerActionSlot("menu") {
                            val backdrop = LocalPlayerActionToolbarBackdrop.current
                            SideEffect { siblingBackdrop = backdrop }
                            Box(Modifier.size(24.dp))
                        })
                    },
                    settings = settings.copy(enabled = useGlass.value),
                )
            }
        }
        compose.runOnIdle {
            assertNotNull(selectorBackdrop)
            assertNull(siblingBackdrop)
            showCompanion.value = false
        }
        compose.runOnIdle {
            assertNotNull(selectorBackdrop)
            showCompanion.value = true
            useGlass.value = false
        }
        compose.runOnIdle { assertNull(selectorBackdrop) }
    }

    fun `simultaneous slot exits settle at sparse anchors without jumping`() {
        val ids = mutableStateOf(listOf("first", "outgoing1", "outgoing2", "last"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Box(Modifier.width(300.dp)) {
                    val actions = ids.value.map { id ->
                        PlayerActionSlot(id) {
                            PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(24.dp).testTag("reflow.$id"))
                        }
                    }
                    PlayerActionToolbar(rememberPlayerActionSlots(actions, false, atTop = false),
                        settings = settings, horizontalInsets = WindowInsets(0.dp), landscape = false,
                        sparseBottomActionsSpacedEvenly = false)
                }
            }
        }
        val first = compose.onNodeWithTag("reflow.first", useUnmergedTree = true)
        val last = compose.onNodeWithTag("reflow.last", useUnmergedTree = true)
        val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val firstCenters = mutableListOf(first.fetchSemanticsNode().boundsInRoot.center.x)
        compose.runOnIdle { ids.value = listOf("first", "last") }
        repeat(50) {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            firstCenters.add(first.fetchSemanticsNode().boundsInRoot.center.x)
        }
        val maxFrameTravel = with(compose.density) { 18.dp.toPx() }
        assertTrue("The retained action must move continuously: $firstCenters",
            firstCenters.zipWithNext().all { (from, to) -> kotlin.math.abs(from - to) <= maxFrameTravel })
        val startAnchor = surface.left + with(compose.density) { (PlayerActionPanelHorizontalInset + 24.dp).toPx() }
        assertEquals(startAnchor, firstCenters.last(), 1f)
        assertEquals(surface.center.x, last.fetchSemanticsNode().boundsInRoot.center.x, 1f)
    }

    fun `even spacing stays continuous when the fourth slot exits`() {
        val showFourthAction = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Box(Modifier.width(360.dp)) {
                    val actions = List(if (showFourthAction.value) 4 else 3) { index ->
                        PlayerActionSlot(index.toString()) {
                            PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(24.dp).testTag("even.reflow.$index"))
                        }
                    }
                    PlayerActionToolbar(rememberPlayerActionSlots(actions, false, atTop = false),
                        settings = settings, horizontalInsets = WindowInsets(0.dp), landscape = false)
                }
            }
        }
        val firstAction = compose.onNodeWithTag("even.reflow.0", useUnmergedTree = true)
        val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val centers = mutableListOf(firstAction.fetchSemanticsNode().boundsInRoot.center.x)
        compose.runOnIdle { showFourthAction.value = false }
        repeat(50) {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            centers += firstAction.fetchSemanticsNode().boundsInRoot.center.x
        }
        val maxFrameTravel = with(compose.density) { 12.dp.toPx() }
        assertTrue("The first action must move continuously: $centers",
            centers.zipWithNext().all { (from, to) -> kotlin.math.abs(from - to) <= maxFrameTravel })
        compose.onNodeWithTag("even.reflow.3", useUnmergedTree = true).assertDoesNotExist()
        val inset = with(compose.density) { PlayerActionPanelHorizontalInset.toPx() }
        val cell = with(compose.density) { PlayerBottomActionCellHeight.toPx() }
        val gap = (surface.width - 2 * inset - 3 * cell) / 4f
        assertEquals(surface.left + inset + cell / 2f + gap, centers.last(), 1f)
    }

    fun `visible slots update order and sparse rows without empty surfaces`() {
        val order = mutableStateOf(listOf("lyrics", "download", "menu"))
        val clicked = mutableListOf<String>()
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Box(Modifier.width(300.dp)) {
                    PlayerActionToolbar(order.value.map { id -> PlayerActionSlot(id) {
                        PlayerActionIcon(R.drawable.play, Color.White, { clicked.add(id) }, Modifier.size(24.dp))
                    } }, Modifier.testTag("toolbar"), settings)
                }
            }
        }
        compose.onAllNodes(hasClickAction()).assertCountEquals(3)
        compose.onAllNodes(hasClickAction())[0].assertWidthIsEqualTo(48.dp).performTouchInput { click() }
        compose.onAllNodes(hasClickAction())[2].performTouchInput { click() }
        compose.runOnIdle { order.value = listOf("menu") }
        compose.onAllNodes(hasClickAction()).assertCountEquals(1)
        compose.onAllNodes(hasClickAction())[0].assertWidthIsEqualTo(56.dp).assertHeightIsEqualTo(56.dp)
            .performTouchInput { click() }
        compose.runOnIdle { order.value = emptyList() }
        compose.onNodeWithTag("toolbar").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("lyrics", "menu", "menu"), clicked) }
    }

    fun `one ordinary action is centered by default`() {
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Box(Modifier.width(300.dp)) {
                    PlayerActionToolbar(listOf(PlayerActionSlot("lyrics") {
                        PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.testTag("default.action"))
                    }), settings = settings, horizontalInsets = WindowInsets(0.dp), landscape = false)
                }
            }
        }
        val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
        val action = compose.onNodeWithTag("default.action", useUnmergedTree = true)
        assertEquals(surface.fetchSemanticsNode().boundsInRoot.center.x,
            action.fetchSemanticsNode().boundsInRoot.center.x, 1f)
    }

    fun `spacing changes one to three ordinary actions in reading order and preserves four and the surface`() {
        val count = mutableStateOf(1)
        val direction = mutableStateOf(LayoutDirection.Ltr)
        val evenlySpaced = mutableStateOf(false)
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
                    Box(Modifier.width(300.dp)) {
                        PlayerActionToolbar(List(count.value) { index ->
                            PlayerActionSlot(index.toString()) {
                                PlayerActionIcon(R.drawable.play, Color.White, {},
                                    Modifier.size(24.dp).testTag("anchor.$index"))
                            }
                        }, settings = settings, horizontalInsets = WindowInsets(0.dp), landscape = false,
                            sparseBottomActionsSpacedEvenly = evenlySpaced.value)
                    }
                }
            }
        }
        val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
        val contentInset = with(compose.density) { PlayerActionPanelHorizontalInset.toPx() }
        val cell = with(compose.density) { 48.dp.toPx() }
        val outerCellInset = contentInset + cell / 2f
        val initialBounds = surface.fetchSemanticsNode().boundsInRoot
        for (layoutDirection in LayoutDirection.entries) for (actionCount in 1..4) for (evenly in listOf(false, true)) {
            compose.runOnIdle {
                direction.value = layoutDirection
                count.value = actionCount
                evenlySpaced.value = evenly
            }
            val bounds = surface.fetchSemanticsNode().boundsInRoot
            assertEquals(initialBounds, bounds)
            val gap = (bounds.width - 2 * contentInset - actionCount * cell) / (actionCount + 1)
            val centers = if (evenly || actionCount == 4) {
                List(actionCount) { index -> bounds.left + outerCellInset + gap * (index + 1) + cell * index }
            } else {
                listOf(bounds.left + outerCellInset, bounds.center.x, bounds.right - outerCellInset).take(actionCount)
            }
            centers.forEachIndexed { index, center ->
                val expected = if (layoutDirection == LayoutDirection.Ltr) center else bounds.left + bounds.right - center
                val action = compose.onNodeWithTag("anchor.$index", useUnmergedTree = true)
                assertEquals(expected, action.fetchSemanticsNode().boundsInRoot.center.x, 1f)
            }
        }
    }

    fun `spacing leaves wide controls and the scrolling layout in place`() =
        playerGlassToolbarCapacityScenarios.`spacing leaves wide controls and the scrolling layout in place`()

    fun `toolbar scrolls when the audio video selector consumes a second touch cell`() =
        playerGlassToolbarCapacityScenarios.`toolbar scrolls when the audio video selector consumes a second touch cell`()

    fun `lower action canvas includes the space beside native glyphs in both modes`() =
        playerGlassToolbarCapacityScenarios.`lower action canvas includes the space beside native glyphs in both modes`()

}
