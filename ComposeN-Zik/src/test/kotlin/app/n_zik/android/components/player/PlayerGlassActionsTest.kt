package app.n_zik.android.components.player

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.ui.styling.BoundedCornerSize
import app.n_zik.android.R
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassAreaMode
import app.n_zik.android.components.glass.GlassContextArea
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.LocalGlassBackdrop
import app.n_zik.android.components.glass.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.GlassQuality
import app.n_zik.android.components.glass.LocalNeutralForegroundTransition
import app.n_zik.android.components.glass.NeutralForegroundDecision
import app.n_zik.android.components.glass.NeutralForegroundTransition
import app.n_zik.android.components.glass.WeightedNeutralDecision
import app.n_zik.android.components.glass.SurfaceForegroundContent
import app.n_zik.android.components.glass.contrastAgainst
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.map

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerGlassActionsTest {
    private val playerGlassDownloadScenarios by lazy { PlayerGlassDownloadScenarios(compose, settings) }

    private val playerGlassActionSpacingScenarios by lazy {
        PlayerGlassActionSpacingScenarios(
            compose,
            settings,
        )
    }

    @get:Rule val compose = createComposeRule()
    private val settings = GlassSettings(film = 0f, rim = 0f, blur = 0f,
        vibrancy = 0f, depth = 0f, amount = 0f)

    @Test fun `missing download shows Download and a completed record only applies to its own song`() =
        playerGlassDownloadScenarios.`missing download shows Download and a completed record only applies to its own song`()

    @Test fun `player controls only start resumable downloads and keep local actions available offline`() =
        playerGlassDownloadScenarios.`player controls only start resumable downloads and keep local actions available offline`()

    @Test fun `offline mode exposes manual downloads only for a cached track or a completed copy`() =
        playerGlassDownloadScenarios.`offline mode exposes manual downloads only for a cached track or a completed copy`()

    @Test fun `mini player describes removal and disables a queued download`() =
        playerGlassDownloadScenarios.`mini player describes removal and disables a queued download`()

    @Test fun `download and cancel keep their press targets and expose state information in each player layout`() =
        playerGlassDownloadScenarios.`download and cancel keep their press targets and expose state information in each player layout`()

    @Test fun `changing action releases and restores its slot progressively`() =
        playerGlassActionSpacingScenarios.`changing action releases and restores its slot progressively`()

    @Test fun `both player bars wait for artwork and animate only the latest available actions together`() =
        playerGlassActionSpacingScenarios.`both player bars wait for artwork and animate only the latest available actions together`()

    @Test fun `bottom toolbar neighbors travel with the selector width and stop when it settles`() =
        playerGlassActionSpacingScenarios.`bottom toolbar neighbors travel with the selector width and stop when it settles`()

    @Test fun `only a selector on a rendered toolbar receives the toolbar glass plate`() =
        playerGlassActionSpacingScenarios.`only a selector on a rendered toolbar receives the toolbar glass plate`()

    @Test fun `simultaneous slot exits settle at sparse anchors without jumping`() =
        playerGlassActionSpacingScenarios.`simultaneous slot exits settle at sparse anchors without jumping`()

    @Test fun `even spacing stays continuous when the fourth slot exits`() =
        playerGlassActionSpacingScenarios.`even spacing stays continuous when the fourth slot exits`()

    @Test fun `actual player action glyphs use their own film during a bright cover transition`() {
        val film = mutableStateOf(1f)
        val single = mutableStateOf(false)
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider(RoundedCornerShape(12.dp)) {
                val scene = rememberCanvasBackdrop { drawRect(Color.White) }
                val decision = NeutralForegroundDecision(Color.White, Color.Black)
                CompositionLocalProvider(LocalGlassContainerBackdrop provides scene,
                    LocalNeutralForegroundTransition provides rememberUpdatedState(NeutralForegroundTransition(
                        listOf(WeightedNeutralDecision(decision, 1f)), decision, 1f))) {
                    SurfaceForegroundContent(Color.White) {
                        Box(Modifier.size(300.dp, 100.dp).background(Color.White)) {
                            val actions = listOf(PlayerActionSlot("play") {
                                PlayerActionIcon(R.drawable.play, Color.Black, {}, Modifier.size(24.dp))
                            }, PlayerActionSlot("download") {
                                PlayerDownloadAction({}, {}, R.drawable.play, Color.Black,
                                    Modifier.size(24.dp), downloadState = Download.STATE_COMPLETED)
                            })
                            PlayerActionToolbar(if (single.value) actions.take(1) else actions,
                                settings = settings.copy(quality = GlassQuality.Performance, film = film.value),
                                nativeBackground = Color.Black, landscape = true)
                        }
                    }
                }
            }
        }
        for (isSingle in listOf(false, true)) for (opacity in listOf(1f, 0f)) {
            compose.runOnIdle { single.value = isSingle; film.value = opacity }
            val plate = if (opacity == 1f) Color.Black else Color.White
            val expectedGlyph = if (opacity == 1f) Color.White else Color.Black
            repeat(if (isSingle) 1 else 2) { index ->
                val pixels = compose.onAllNodes(hasClickAction())[index].captureToImage().toPixelMap()
                val center = buildList {
                    for (y in pixels.height * 2 / 5 until pixels.height * 3 / 5)
                        for (x in pixels.width * 2 / 5 until pixels.width * 3 / 5) add(pixels[x, y])
                }
                val glyph = if (opacity == 1f) center.maxBy { it.luminance() }
                    else center.minBy { it.luminance() }
                assertEquals("single=$isSingle film=$opacity action=$index", expectedGlyph, glyph)
                assertTrue(contrastAgainst(glyph, plate) >= 3f)
            }
        }
    }

    @Test fun `dragging a single lower action moves the full glass plate with Jelly`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider(RoundedCornerShape(0.dp)) {
                val scene = rememberCanvasBackdrop { drawRect(Color.Red) }
                CompositionLocalProvider(LocalGlassContainerBackdrop provides scene) {
                    Box(Modifier.size(300.dp, 120.dp).background(Color.Black).testTag("single.toolbar.root"),
                        contentAlignment = Alignment.Center) {
                        PlayerActionToolbar(listOf(PlayerActionSlot("only") {
                            PlayerActionIcon(R.drawable.play, Color.Cyan, {}, Modifier.size(24.dp))
                        }), settings = settings.copy(tintStrength = 0f), landscape = true)
                    }
                }
            }
        }
        val root = compose.onNodeWithTag("single.toolbar.root")
        val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
        val original = surface.assertWidthIsEqualTo(276.dp).fetchSemanticsNode().boundsInRoot
        val origin = root.fetchSemanticsNode().boundsInRoot.topLeft
        val x = (original.right - origin.x + with(compose.density) { 1.dp.toPx() }).toInt()
        val y = (original.center.y - origin.y).toInt()
        val insideX = (original.right - origin.x - with(compose.density) { 12.dp.toPx() }).toInt()
        assertTrue(root.captureToImage().toPixelMap()[insideX, y].red > .7f)
        assertEquals(Color.Black, root.captureToImage().toPixelMap()[x, y])
        val action = compose.onAllNodes(hasClickAction())[0]
        action.performTouchInput { down(center); moveTo(center + Offset(100f, 0f), 200) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(400)
        val held = root.captureToImage().toPixelMap()[x, y]
        assertTrue("Jelly moves the glass at the far edge away from the single action", held.red > .7f)
        action.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1500)
        val released = root.captureToImage().toPixelMap()
        assertTrue(released[insideX, y].red > .7f)
        assertEquals(Color.Black, released[x, y])
    }

    @Test fun `lower toolbar individual clips follow configured ordinary corners in native and Glass`() {
        val radius = mutableStateOf(0.dp)
        val glass = mutableStateOf(false)
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider(RoundedCornerShape(BoundedCornerSize(radius.value, .15f))) {
                Box(Modifier.size(300.dp, 100.dp).background(Color.Black)) {
                    PlayerActionToolbar(listOf("first", "second").map { id ->
                        PlayerActionSlot(id, nativeHeight = 48.dp) {
                            // Paint the actual action glyph canvas up to its clip, exposing its corners.
                            PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(48.dp).background(Color.White).testTag("corner.glyph.$id"))
                        }
                    }, settings = settings.copy(enabled = glass.value), landscape = true)
                }
            }
        }
        for (value in listOf(0.dp, 4.dp, 50.dp)) {
            compose.runOnIdle { radius.value = value; glass.value = false }
            val native = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
            val glyphs = listOf("first", "second").map {
                compose.onNodeWithTag("corner.glyph.$it", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            }
            for (enabled in listOf(false, true)) {
                compose.runOnIdle { glass.value = enabled }
                assertEquals(native, compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot })
                assertEquals(glyphs, listOf("first", "second").map {
                    compose.onNodeWithTag("corner.glyph.$it", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                })
                val pixels = compose.onAllNodes(hasClickAction())[0].captureToImage().toPixelMap()
                val corner = with(compose.density) { 4.dp.roundToPx() }
                assertEquals("Ordinary corners preserve the glyph canvas at radius=$value glass=$enabled",
                    Color.White, pixels[corner, corner])
                assertEquals(Color.White, pixels[pixels.width / 2, pixels.height / 2])
            }
        }
    }
    @Test fun `upper bubbles keep separate forty dp targets and native twenty four dp glyph targets`() {
        val glass = mutableStateOf(true)
        var closes = 0
        var menus = 0
        var home = 0
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Row {
                    PlayerTopAction(R.drawable.chevron_down, Color.White, 180f, { closes++ },
                        settings.copy(enabled = glass.value))
                    PlayerTopAction(R.drawable.ellipsis_vertical, Color.White, 180f, { menus++ },
                        settings.copy(enabled = glass.value))
                    PlayerTopAction(R.drawable.ic_launcher_monochrome, Color.White, 0f, { home++ },
                        settings.copy(enabled = glass.value), contentDescription = "Player home")
                }
            }
        }
        for (enabled in listOf(true, false)) {
            compose.runOnIdle { glass.value = enabled }
            compose.onAllNodes(hasClickAction()).assertCountEquals(3)
            for (i in 0..2) compose.onAllNodes(hasClickAction())[i]
                .assertWidthIsEqualTo(40.dp)
                .assertHeightIsEqualTo(40.dp)
                .performTouchInput { click() }
        }
        compose.runOnIdle { assertEquals(2, closes); assertEquals(2, menus); assertEquals(2, home) }
    }

    @Test fun `upper contour mode keeps native target while material modes use bubbles`() {
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                PlayerTopAction(R.drawable.chevron_down, Color.White, 0f, {},
                    settings.copy(areaModes = mapOf(GlassArea.ActionButtons to mode.value)))
            }
        }
        GlassAreaMode.entries.forEach { value ->
            compose.runOnIdle { mode.value = value }
            compose.onAllNodes(hasClickAction()).assertCountEquals(1)
            compose.onAllNodes(hasClickAction())[0].assertWidthIsEqualTo(40.dp)
        }
    }

    @Test fun `visible slots update order and sparse rows without empty surfaces`() =
        playerGlassActionSpacingScenarios.`visible slots update order and sparse rows without empty surfaces`()

    @Test fun `one ordinary action is centered by default`() =
        playerGlassActionSpacingScenarios.`one ordinary action is centered by default`()

    @Test fun `spacing changes one to three ordinary actions in reading order and preserves four and the surface`() =
        playerGlassActionSpacingScenarios.`spacing changes one to three ordinary actions in reading order and preserves four and the surface`()

    @Test fun `spacing leaves wide controls and the scrolling layout in place`() =
        playerGlassActionSpacingScenarios.`spacing leaves wide controls and the scrolling layout in place`()

    @Test fun `group owns one click long click and disabled target per action in both modes`() {
        val glass = mutableStateOf(true)
        var clicks = 0
        var holds = 0
        var disabled = 0
        var queue = 0
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Box(Modifier.width(280.dp).clickable { queue++ }) {
                    PlayerActionToolbar(listOf(
                        PlayerActionSlot("lyrics") { PlayerActionIcon(R.drawable.play, Color.White,
                            { clicks++ }, Modifier.size(24.dp), onLongClick = { holds++ }) },
                        PlayerActionSlot("shuffle") { PlayerActionIcon(R.drawable.shuffle, Color.Gray,
                            { disabled++ }, Modifier.size(24.dp), enabled = false) },
                    ), settings = settings.copy(enabled = glass.value))
                }
            }
        }
        for (enabled in listOf(true, false)) {
            compose.runOnIdle { glass.value = enabled }
            // The first click node is the queue parent. Child presses must not reach it.
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(3)
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true)[1].performTouchInput { click() }
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true)[1].performTouchInput { longClick() }
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true)[2].assertIsNotEnabled()
                .performTouchInput { click() }
        }
        compose.runOnIdle { assertEquals(2, clicks); assertEquals(2, holds); assertEquals(0, disabled); assertEquals(0, queue) }
    }

    @Test fun `glass action drag stays on its button while outside gesture can open queue`() {
        var queueDrags = 0
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Box(Modifier.size(200.dp, 100.dp).testTag("queue.drag.surface").pointerInput(Unit) {
                    detectVerticalDragGestures { change, amount ->
                        change.consume()
                        if (amount < 0f) queueDrags++
                    }
                }) {
                    PlayerActionToolbar(listOf("a", "b").map { id -> PlayerActionSlot(id) {
                        PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp))
                    } }, settings = settings)
                }
            }
        }
        compose.onAllNodes(hasClickAction())[0].performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(0, queueDrags) }
        compose.onNodeWithTag("queue.drag.surface").performTouchInput {
            swipe(androidx.compose.ui.geometry.Offset(190f, 95f), androidx.compose.ui.geometry.Offset(190f, 65f), 300)
        }
        compose.runOnIdle { assertTrue(queueDrags > 0) }
    }

    @Test @Config(qualifiers = "w600dp-h900dp")
    fun `toolbar scrolls when the audio video selector consumes a second touch cell`() =
        playerGlassActionSpacingScenarios.`toolbar scrolls when the audio video selector consumes a second touch cell`()

    @Test @Config(qualifiers = "w600dp-h900dp")
    fun `lower action canvas includes the space beside native glyphs in both modes`() =
        playerGlassActionSpacingScenarios.`lower action canvas includes the space beside native glyphs in both modes`()

    @Test fun `queue tap feedback keeps each toolbar button clickable in both modes`() {
        val glass = mutableStateOf(false)
        val interaction = MutableInteractionSource()
        var opens = 0
        var buttonClicks = 0
        compose.setContent { PlayerGlassActionAppearance.AppearanceProvider {
            Box(Modifier.size(300.dp, 100.dp).background(Color.Black)
                .playerActionQueueTap(true, interaction) { opens++ }.testTag("queue.canvas"),
                contentAlignment = Alignment.Center) {
                PlayerActionToolbar(listOf("lyrics", "menu").map { id -> PlayerActionSlot(id) {
                    PlayerActionIcon(R.drawable.play, Color.White, { buttonClicks++ },
                        Modifier.size(24.dp).testTag("queue.button.$id"))
                } }, settings = settings.copy(enabled = glass.value), landscape = true, queueTapInteraction = interaction)
            }
        } }
        for (enabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = enabled }
            compose.onNodeWithTag("queue.button.lyrics", useUnmergedTree = true).performTouchInput { click() }
            compose.onNodeWithTag("queue.button.menu", useUnmergedTree = true).performTouchInput { click() }
            val host = compose.onNodeWithTag("queue.canvas")
            val before = host.captureToImage().toPixelMap()
            host.performTouchInput { down(androidx.compose.ui.geometry.Offset(center.x, 2f)) }
            compose.mainClock.advanceTimeBy(200)
            val pressed = host.captureToImage().toPixelMap()
            for (x in 0 until before.width) for (y in 0 until minOf(10, before.height))
                assertEquals("Empty-space press paints no full-width queue indication glass=$enabled", before[x, y], pressed[x, y])
            host.performTouchInput { up() }
        }
        compose.runOnIdle {
            assertEquals(2, opens)
            assertEquals(4, buttonClicks)
        }
    }

    @Test fun `download queues and active progress cancel once while completed icon invokes download`() =
        playerGlassDownloadScenarios.`download queues and active progress cancel once while completed icon invokes download`()

    @Test @Config(qualifiers = "w800dp-h1200dp")
    fun `both fifty six dp toolbars preserve glyphs distribution and safe margins`() =
        playerGlassActionSpacingScenarios.`both fifty six dp toolbars preserve glyphs distribution and safe margins`()

    @Test fun `landscape panels consume safe insets once and retain twelve dp margins`() =
        playerGlassActionSpacingScenarios.`landscape panels consume safe insets once and retain twelve dp margins`()

    @Test fun `host height uses exact twenty dp slots for both presentations and has no empty increment`() =
        playerGlassActionSpacingScenarios.`host height uses exact twenty dp slots for both presentations and has no empty increment`()

    @Test fun `scoped disabled and master off restore native padding through mode and visibility toggles`() {
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        val master = mutableStateOf(true)
        val visible = mutableStateOf(true)
        val next = mutableStateOf(false)
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                val configured = settings.copy(enabled = master.value,
                    areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.GlassAndContour),
                    contextModes = mapOf(GlassContextArea(GlassScope.PlayerActions, GlassArea.ActionButtons) to mode.value))
                val layout = rememberPlayerActionToolbarLayout(configured)
                Column(Modifier.width(300.dp).height(layout.hostHeight(if (next.value) 90.dp else 50.dp))
                    .testTag("padding.host"), verticalArrangement = Arrangement.SpaceAround) {
                    if (next.value) Box(Modifier.height(40.dp))
                    PlayerActionToolbar(if (visible.value) listOf(PlayerActionSlot("action") {
                        PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp).testTag("padding.glyph"))
                    }) else emptyList(), settings = configured, layout = layout)
                }
            }
        }
        for (upcoming in listOf(false, true)) for (enabled in listOf(true, false, true)) {
            for (treatment in GlassAreaMode.entries + GlassAreaMode.Disabled) {
                compose.runOnIdle { next.value = upcoming; master.value = enabled; mode.value = treatment }
                compose.onNodeWithTag("padding.host").assertHeightIsEqualTo(
                    (if (upcoming) 90.dp else 50.dp) + 32.dp)
                compose.onNodeWithTag(if (enabled && treatment.hasMaterial) "player.actionToolbar.material"
                    else "player.actionToolbar.native", useUnmergedTree = true)
                    .assertHeightIsEqualTo(56.dp)
                compose.onNodeWithTag("padding.glyph", useUnmergedTree = true).assertHeightIsEqualTo(24.dp)
            }
        }
        compose.runOnIdle { mode.value = GlassAreaMode.GlassAndContour; visible.value = false }
        compose.onNodeWithTag("padding.host").assertHeightIsEqualTo(90.dp)
        compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun `top and lower materials reflect changing background only sources`() {
        val background = mutableStateOf(Color.Red)
        compose.setContent {
            val scene = rememberCanvasBackdrop { drawRect(background.value) }
            PlayerGlassActionAppearance.AppearanceProvider {
                CompositionLocalProvider(LocalGlassBackdrop provides scene, LocalGlassContainerBackdrop provides scene) {
                    Column {
                        Box(Modifier.testTag("top")) { PlayerTopAction(R.drawable.chevron_down, Color.White, 0f, {}, settings) }
                        PlayerActionToolbar(listOf("a", "menu").map { id -> PlayerActionSlot(id) {
                            PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp))
                        } }, Modifier.testTag("bottom"), settings)
                    }
                }
            }
        }
        fun assertSamples(expected: Color) {
            for (tag in listOf("top", "bottom")) {
                val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
                val x = pixels.width / 2
                val actual = pixels[x, pixels.height / 8]
                assertEquals(expected.red, actual.red, .08f)
                assertEquals(expected.blue, actual.blue, .08f)
            }
        }
        assertSamples(Color.Red)
        compose.runOnIdle { background.value = Color.Blue }
        assertSamples(Color.Blue)
    }

    @Test fun `queue swipe respects changes while tap remains available`() {
        val swipeEnabled = mutableStateOf(false)
        var taps = 0
        var swipes = 0
        compose.setContent {
            Box(Modifier.size(160.dp)
                .playerActionQueueTap(enabled = true) { taps++ }
                .playerActionQueueSwipe(swipeEnabled.value) { swipes++ }
                .testTag("queue-gestures"),
            )
        }
        val panel = compose.onNodeWithTag("queue-gestures")
        panel.performTouchInput { swipeUp() }
        compose.runOnIdle {
            assertEquals(0, taps)
            assertEquals(0, swipes)
            swipeEnabled.value = true
        }
        panel.performTouchInput { swipeUp() }
        compose.runOnIdle {
            assertEquals(0, taps)
            assertEquals(1, swipes)
            swipes = 0
            swipeEnabled.value = false
        }
        panel.performTouchInput { swipeUp() }
        panel.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, taps)
            assertEquals(0, swipes)
        }
    }

}
