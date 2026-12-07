package app.n_zik.android.components.player

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.enums.PlayerActionBarWidth
import app.n_zik.android.R
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.backdrop.Backdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.flow.map
import androidx.compose.ui.test.junit4.ComposeContentTestRule

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PlayerGlassActionSpacingScenarios(
    private val compose: ComposeContentTestRule,
    private val settings: GlassSettings,
) {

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

    fun `spacing leaves wide controls and the scrolling layout in place`() {
        val rowWidth = mutableStateOf(350.dp)
        val wide = mutableStateOf(true)
        val evenlySpaced = mutableStateOf(false)
        val scroll = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Box(Modifier.width(rowWidth.value)) {
                    val actions = List(3) { index ->
                        val wideControl = wide.value && index == 1
                        PlayerActionSlot(index.toString(), spansTwoCells = wideControl) {
                            if (wideControl) Box(Modifier.size(96.dp, 24.dp).testTag("spacing.$index"))
                            else PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.testTag("spacing.$index"))
                        }
                    }
                    PlayerActionToolbar(actions, settings = settings, horizontalInsets = WindowInsets(0.dp),
                        landscape = true, sparseBottomActionsSpacedEvenly = evenlySpaced.value)
                }
            }
        }

        fun firstBounds() = compose.onNodeWithTag("spacing.0", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        compose.onAllNodes(scroll).assertCountEquals(0)
        val wideBounds = firstBounds()
        compose.runOnIdle { evenlySpaced.value = true }
        assertEquals(wideBounds, firstBounds())
        compose.runOnIdle {
            evenlySpaced.value = false
            wide.value = false
            rowWidth.value = 140.dp
        }
        compose.onAllNodes(scroll).assertCountEquals(1)
        val scrolledLayoutBounds = firstBounds()
        compose.runOnIdle { evenlySpaced.value = true }
        compose.onAllNodes(scroll).assertCountEquals(1)
        assertEquals(scrolledLayoutBounds, firstBounds())
        compose.onNodeWithTag("spacing.2", useUnmergedTree = true).performScrollTo()
    }

    fun `toolbar scrolls when the audio video selector consumes a second touch cell`() {
        val glass = mutableStateOf(false)
        val width = mutableStateOf(350.dp)
        val video = mutableStateOf(false)
        val preset = mutableStateOf(PlayerActionBarWidth.Medium)
        val scroll = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        compose.setContent { PlayerGlassActionAppearance.AppearanceProvider {
            Box(Modifier.width(width.value)) {
                val actions = List(5) { index ->
                    val double = index == 2 && video.value
                    PlayerActionSlot(index.toString(), spansTwoCells = double) {
                        if (double) Box(Modifier.size(96.dp, 24.dp))
                        else PlayerActionIcon(R.drawable.play, Color.White, {})
                    }
                } + PlayerActionSlot("menu") {
                    PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.testTag("overflow.menu"))
                }
                PlayerActionToolbar(actions, settings = settings.copy(enabled = glass.value),
                    horizontalInsets = WindowInsets(0.dp), landscape = true, widthPreset = preset.value)
            }
        } }
        for (glassEnabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = glassEnabled; width.value = 350.dp; video.value = false }
            compose.onAllNodes(scroll).assertCountEquals(0)
            compose.runOnIdle { video.value = true }
            compose.onAllNodes(scroll).assertCountEquals(1)
            compose.onNodeWithTag("player.actionToolbar.row", useUnmergedTree = true)
                .assertHeightIsEqualTo(56.dp)
            compose.onNodeWithTag("overflow.menu", useUnmergedTree = true).performScrollTo()
            compose.runOnIdle { width.value = 420.dp }
            compose.onAllNodes(scroll).assertCountEquals(0)
            compose.runOnIdle { width.value = 350.dp; video.value = false; preset.value = PlayerActionBarWidth.Small }
            compose.onAllNodes(scroll).assertCountEquals(1)
            compose.onNodeWithTag("overflow.menu", useUnmergedTree = true).performScrollTo()
            compose.runOnIdle { preset.value = PlayerActionBarWidth.Medium }
            compose.onAllNodes(scroll).assertCountEquals(0)
        }
    }

    fun `lower action canvas includes the space beside native glyphs in both modes`() {
        val glass = mutableStateOf(false)
        val clicked = IntArray(6)
        compose.setContent { PlayerGlassActionAppearance.AppearanceProvider {
            Box(Modifier.size(360.dp, 82.dp), contentAlignment = Alignment.Center) {
                PlayerActionToolbar(List(6) { index -> PlayerActionSlot("action.$index") {
                    PlayerActionIcon(R.drawable.play, Color.White, { clicked[index]++ },
                        Modifier.size(24.dp).testTag("canvas.glyph.$index"))
                } }, settings = settings.copy(enabled = glass.value), landscape = true)
            }
        } }
        var baseline: List<androidx.compose.ui.geometry.Rect>? = null
        for (enabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = enabled }
            val glyphs = (0..5).map { compose.onNodeWithTag("canvas.glyph.$it", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot }
            if (baseline == null) baseline = glyphs else assertEquals("Glyph bounds stay native", baseline, glyphs)
            compose.onAllNodes(hasClickAction()).assertCountEquals(6)
            val surface = compose.onNodeWithTag(if (enabled) "player.actionToolbar.material" else "player.actionToolbar.native",
                useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            for (index in 0..5) {
                val target = compose.onAllNodes(hasClickAction())[index]
                    .assertHeightIsEqualTo(48.dp)
                val bounds = target.fetchSemanticsNode().boundsInRoot
                assertTrue("Every action canvas stays within the toolbar's side margins glass=$enabled index=$index surface=$surface bounds=$bounds",
                    bounds.left >= surface.left - 1f && bounds.right <= surface.right + 1f)
                assertTrue("The capsule contains its full canvas glass=$enabled index=$index surface=$surface bounds=$bounds",
                    bounds.top >= surface.top - 1f && bounds.bottom <= surface.bottom + 1f)
                val availableWidth = minOf(with(compose.density) { 48.dp.toPx() },
                    if (index > 0) glyphs[index].center.x - glyphs[index - 1].center.x else Float.POSITIVE_INFINITY,
                    if (index < glyphs.lastIndex) glyphs[index + 1].center.x - glyphs[index].center.x else Float.POSITIVE_INFINITY)
                assertEquals("Canvas fills available space without overlapping its neighbor", availableWidth, bounds.width, 1f)
                assertEquals(glyphs[index].center.x, bounds.center.x, .5f)
                assertTrue("Canvas extends beyond the original glyph", bounds.left < glyphs[index].left)
                target.performTouchInput { click(androidx.compose.ui.geometry.Offset(2f, center.y)) }
                target.performTouchInput { click(androidx.compose.ui.geometry.Offset(center.x, 2f)) }
            }
        }
        compose.runOnIdle { clicked.forEach { assertEquals("Exactly one action owns both sides of each expanded canvas", 4, it) } }
    }

    fun `both fifty six dp toolbars preserve glyphs distribution and safe margins`() {
        val glass = mutableStateOf(false)
        val width = mutableStateOf(360.dp)
        val count = mutableStateOf(6)
        val nextSongs = mutableStateOf(false)
        val downloadState = mutableStateOf(Download.STATE_COMPLETED)
        val safeInsets = mutableStateOf(WindowInsets(0.dp))
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                val currentSettings = settings.copy(enabled = glass.value)
                val layout = rememberPlayerActionToolbarLayout(currentSettings)
                Column(Modifier.requiredWidth(width.value)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Row(Modifier.padding(safeInsets.value.asPaddingValues())
                            .fillMaxWidth(PlayerControlsWidthFraction).height(40.dp).testTag("top.row")) {}
                    }
                    Column(Modifier.fillMaxWidth()
                        .height(layout.hostHeight(if (nextSongs.value) 90.dp else 50.dp))
                        .testTag("geometry.host"), verticalArrangement = Arrangement.SpaceAround) {
                        if (nextSongs.value) Box(Modifier.fillMaxWidth().height(50.dp).testTag("next.preview"))
                        PlayerActionToolbar(List(count.value) { index -> PlayerActionSlot(
                            if (index == 5) "arrow" else index.toString(), nativeHeight = if (index == 1) 20.dp else 24.dp,
                        ) {
                            if (index == 2) PlayerDownloadAction({}, {}, R.drawable.download, Color.White,
                                Modifier.size(24.dp).testTag("glyph.$index"), downloadState = downloadState.value)
                            else PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(if (index == 1) 20.dp else 24.dp).testTag("glyph.$index"))
                        } }, Modifier.testTag("geometry"), currentSettings, layout,
                            horizontalInsets = safeInsets.value, landscape = false)
                    }
                }
            }
        }
        for (viewport in listOf(400.dp, 720.dp))
            for (actionCount in listOf(1, 6)) for (state in listOf(Download.STATE_COMPLETED, Download.STATE_QUEUED))
            for (showNext in listOf(false, true)) for (inset in listOf(false, true)) {
            compose.runOnIdle {
                width.value = viewport; count.value = actionCount
                downloadState.value = state; nextSongs.value = showNext; glass.value = false
                safeInsets.value = if (inset) WindowInsets(left = 20.dp, right = 30.dp) else WindowInsets(0.dp)
            }
            val native = (0 until actionCount).map { compose.onNodeWithTag("glyph.$it", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
            compose.onNodeWithTag("player.actionToolbar.native", useUnmergedTree = true)
                .assertHeightIsEqualTo(56.dp)
            val preview = if (showNext) compose.onNodeWithTag("next.preview").fetchSemanticsNode().boundsInRoot else null
            compose.onNodeWithTag("geometry.host").assertHeightIsEqualTo(if (showNext) 122.dp else 82.dp)
            compose.runOnIdle { glass.value = true }
            val decorated = (0 until actionCount).map { compose.onNodeWithTag("glyph.$it", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
            val top = compose.onNodeWithTag("top.row").fetchSemanticsNode().boundsInRoot
            val host = compose.onNodeWithTag("geometry.host").fetchSemanticsNode().boundsInRoot
            val materialNode = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
            val material = materialNode.assertHeightIsEqualTo(56.dp).fetchSemanticsNode().boundsInRoot
            compose.onNodeWithTag("geometry.host").assertHeightIsEqualTo(if (showNext) 122.dp else 82.dp)
            assertEquals(top.left, material.left, .5f)
            assertEquals(top.right, material.right, .5f)
            val actualRow = compose.onNodeWithTag("player.actionToolbar.row", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val rowLeft = actualRow.left
            val rowRight = actualRow.right
            val slots = List(actionCount) { index -> compose.onNodeWithTag("player.actionSlot.$index", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot }
            val context = "viewport=$viewport count=$actionCount state=$state preview=$showNext " +
                "inset=$inset row=$actualRow canvas=$material slots=$slots"
            assertEquals("Both modes keep the glyphs aligned $context", native, decorated)
            if (actionCount > 1) {
                slots.zipWithNext().forEach { (left, right) ->
                    assertTrue("Configured action order and nonoverlapping slots are retained $context", left.right <= right.left + 1f)
                }
                assertTrue("SpaceEvenly leaves space at both row ends $context",
                    slots.first().left > rowLeft && slots.last().right < rowRight)
            }
            compose.onAllNodes(hasClickAction()).assertCountEquals(actionCount)
            val targets = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
            targets.forEach { target ->
                assertTrue("Full interaction canvas stays inside the capsule $context target=$target",
                    target.left >= material.left - 1f && target.right <= material.right + 1f &&
                        target.top >= material.top - 1f && target.bottom <= material.bottom + 1f)
            }
            targets.zipWithNext().forEach { (left, right) ->
                assertTrue("Adjacent interaction canvases do not overlap $context", left.right <= right.left + 1f)
            }
            if (showNext) assertEquals(preview, compose.onNodeWithTag("next.preview").fetchSemanticsNode().boundsInRoot)
            assertTrue("material top fits enlarged container", material.top >= host.top - .5f)
            assertTrue("material bottom fits enlarged container", material.bottom <= host.bottom + .5f)
        }
    }

    fun `landscape panels consume safe insets once and retain twelve dp margins`() {
        val width = mutableStateOf(720.dp)
        val glass = mutableStateOf(true)
        val safeInsets = WindowInsets(left = 20.dp, right = 30.dp)
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Row(Modifier.requiredWidth(width.value).windowInsetsPadding(safeInsets)) {
                    Box(Modifier.weight(1f).height(82.dp))
                    Box(Modifier.weight(1f).height(82.dp).testTag("landscape.panel")) {
                        PlayerActionToolbar(List(3) { index -> PlayerActionSlot(index.toString()) {
                            PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(24.dp).testTag("landscape.glyph.$index"))
                        } }, settings = settings.copy(enabled = glass.value),
                            horizontalInsets = safeInsets, landscape = true)
                    }
                }
            }
        }
        for (viewport in listOf(440.dp, 720.dp)) {
            compose.runOnIdle { width.value = viewport; glass.value = false }
            val original = (0..2).map { compose.onNodeWithTag("landscape.glyph.$it", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot }
            compose.runOnIdle { glass.value = true }
            val panel = compose.onNodeWithTag("landscape.panel").fetchSemanticsNode().boundsInRoot
            val material = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
                .assertHeightIsEqualTo(56.dp).fetchSemanticsNode().boundsInRoot
            val margin = with(compose.density) { 12.dp.toPx() }
            assertEquals(panel.left + margin, material.left, .5f)
            assertEquals(panel.right - margin, material.right, .5f)
            original.forEachIndexed { index, before ->
                val after = compose.onNodeWithTag("landscape.glyph.$index", useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot
                assertEquals("native panel action center", before.center.x, after.center.x, .5f)
                assertEquals(before.width, after.width, .5f)
            }
        }
    }

    fun `host height uses exact twenty dp slots for both presentations and has no empty increment`() {
        val layout = PlayerActionToolbarLayout()
        assertEquals(82.dp, layout.hostHeight(50.dp))
        layout.reconcile(listOf(PlayerActionSlot("equalizer", 20.dp) {}))
        assertEquals(86.dp, layout.hostHeight(50.dp))
        layout.configure(settings)
        assertEquals(86.dp, layout.hostHeight(50.dp))
        layout.reconcile(emptyList())
        assertEquals(50.dp, layout.hostHeight(50.dp))
    }
}
