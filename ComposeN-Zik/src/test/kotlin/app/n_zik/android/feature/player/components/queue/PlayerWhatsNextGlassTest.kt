package app.n_zik.android.feature.player.components.queue

import kotlin.math.abs

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.R
import app.n_zik.android.data.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.data.settings.playerActionBarWidthKey
import app.n_zik.android.data.settings.playerTimelineSizeKey
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.feedback.GlassGroupElevation
import app.n_zik.android.design.glass.feedback.LocalGlassGroupElevation
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.feature.library.options.SongsNumber
import app.n_zik.android.feature.player.components.actions.JoinedPlayerActionPanel
import app.n_zik.android.feature.player.components.actions.PagerViewPort
import app.n_zik.android.feature.player.components.actions.PlayerActionPanel
import app.n_zik.android.feature.player.components.actions.PlayerActionPanelHorizontalInset
import app.n_zik.android.feature.player.components.actions.PlayerActionSlot
import app.n_zik.android.feature.player.components.actions.PlayerActionToolbar
import app.n_zik.android.feature.player.components.actions.PlayerBottomActionCellHeight
import app.n_zik.android.feature.player.components.actions.PlayerControlsWidthFraction
import app.n_zik.android.feature.player.components.actions.playerJoinedActionPanelExtraHeight
import app.n_zik.android.feature.player.components.actions.rememberPlayerActionBarWidth
import app.n_zik.android.feature.player.components.actions.rememberPlayerActionToolbarLayout
import app.n_zik.android.feature.player.options.PlayerActionBarWidth
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewContext
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewScene

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerWhatsNextGlassTest {
    private val playerWhatsNextLayoutScenarios by lazy { PlayerWhatsNextLayoutScenarios(compose) }

    @get:Rule val compose = createComposeRule()

    @Test fun `upcoming floating button reflects its rendered plate instead of bypassing to raw player pixels`() {
        val film = mutableStateOf(.45f)
        val nativeRole = mutableStateOf(Color.Black)
        val color = mutableStateOf(Color.Blue)
        val optics = GlassSettings(enabled = true, blur = 0f, film = 0f, rim = 0f,
            depth = 0f, amount = 0f, vibrancy = 0f)
        compose.setContent { playerWhatsNextLayoutScenarios.AppearanceProvider {
            val player = rememberCanvasBackdrop { drawRect(color.value) }
            val unrelated = rememberCanvasBackdrop { drawRect(Color.Green) }
            CompositionLocalProvider(LocalGlassContainerBackdrop provides player,
                LocalGlassMaterialSource provides player, LocalGlassBackdrop provides unrelated) {
                Box(Modifier.requiredWidth(320.dp).height(100.dp).background(Color.Blue).testTag("next.material.scene")) {
                    PlayerWhatsNextGlassSurface(nativeRole.value, optics.copy(film = film.value), false, WindowInsets(0)) { surface ->
                        Row(surface.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                            PlayerWhatsNextAction(R.drawable.play, Color.Transparent, {}, settings = optics)
                        }
                    }
                }
            }
        } }
        fun assertButtonMatchesPlate(): Color {
            val root = compose.onNodeWithTag("next.material.scene").fetchSemanticsNode().boundsInRoot
            val button = compose.onNodeWithTag("player.whatsNext.action.canvas", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val pixels = compose.onNodeWithTag("next.material.scene").captureToImage().toPixelMap()
            val x = (button.center.x - root.left).toInt()
            val y = (button.center.y - root.top).toInt()
            val expected = pixels[(x + 80).coerceAtMost(pixels.width - 1), y]
            val actual = pixels[x, y]
            assertEquals("Button must include its parent panel red", expected.red, actual.red, .04f)
            assertEquals("Button must include its parent panel green", expected.green, actual.green, .04f)
            assertEquals("Button must include its parent panel blue", expected.blue, actual.blue, .04f)
            assertTrue("Unrelated page must stay outside player optics", actual.green < actual.blue)
            return actual
        }
        val initial = assertButtonMatchesPlate()
        compose.runOnIdle { film.value = .85f }
        val updated = assertButtonMatchesPlate()
        assertTrue("Mounted button must observe plate film updates", abs(initial.blue - updated.blue) > .025f)
        compose.runOnIdle { color.value = Color(0.3f, 0.1f, 0.9f) }
        assertButtonMatchesPlate()
        for (role in listOf(Color.Blue, Color.Magenta)) {
            compose.runOnIdle { nativeRole.value = role.copy(alpha = .3f); film.value = 1f }
            val actual = assertButtonMatchesPlate()
            assertEquals("Native role red survives while Glass owns coverage", role.red, actual.red, .02f)
            assertEquals("Native role green survives while Glass owns coverage", role.green, actual.green, .02f)
            assertEquals("Native role blue survives while Glass owns coverage", role.blue, actual.blue, .02f)
        }
    }

    @Test fun `landscape square cover and native carousel viewport end above unchanged toolbar bottom`() =
        playerWhatsNextLayoutScenarios.`landscape square cover and native carousel viewport end above unchanged toolbar bottom`()

    @Test fun `landscape information including overflowing rail stays four dp below safe top without moving toolbar`() =
        playerWhatsNextLayoutScenarios.`landscape information including overflowing rail stays four dp below safe top without moving toolbar`()

    @Test fun `landscape upcoming songs preserve the measured default toolbar baseline in every mode`() =
        playerWhatsNextLayoutScenarios.`landscape upcoming songs preserve the measured default toolbar baseline in every mode`()

    @Test fun `joined panel keeps the Glass geometry and adds the matching Normal gap`() {
        val landscape = mutableStateOf(false)
        val joined = mutableStateOf(false)
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        compose.setContent {
            playerWhatsNextLayoutScenarios.AppearanceProvider {
                val settings = GlassSettings(areaModes = mapOf(GlassArea.ActionButtons to mode.value))
                val layout = rememberPlayerActionToolbarLayout(settings)
                val preview: @Composable () -> Unit = {
                    PlayerWhatsNextGlassSurface(Color.Black, settings, landscape.value, drawSurface = !joined.value) { surface ->
                        Box(surface.fillMaxWidth().height(40.dp))
                    }
                }
                val toolbar: @Composable () -> Unit = {
                    PlayerActionToolbar(listOf("a", "b").map { PlayerActionSlot(it, 24.dp) {} }, settings = settings, layout = layout, landscape = landscape.value, drawSurface = !joined.value)
                }
                Box(Modifier.requiredWidth(320.dp).requiredHeight(layout.hostHeight(90.dp + playerJoinedActionPanelExtraHeight(settings)))) {
                    if (joined.value) JoinedPlayerActionPanel(layout, landscape.value, settings, Color.Black, preview, toolbar)
                    else PlayerActionPanel(layout, landscape.value) { preview(); toolbar() }
                }
            }
        }
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        for (wide in listOf(false, true)) for (optics in GlassAreaMode.entries) {
            compose.runOnIdle { landscape.value = wide; mode.value = optics; joined.value = false }
            val upper = bounds("player.whatsNext.surface")
            val lower = bounds("player.actionToolbar.row")
            compose.runOnIdle { joined.value = true }
            val joinedUpper = bounds("player.whatsNext.surface")
            val joinedLower = bounds("player.actionToolbar.row")
            val plate = bounds("player.actionPanel.joined")
            val panelPadding = with(compose.density) { if (optics.hasMaterial) 0f else 4.dp.toPx() }
            val extraGap = with(compose.density) { if (optics.hasMaterial) 0f else PlayerWhatsNextGlassVerticalInset.toPx() }
            assertEquals(lower.top - upper.bottom + extraGap, joinedLower.top - joinedUpper.bottom, 1f)
            assertEquals(upper.width, joinedUpper.width, 1f)
            assertEquals(upper.height, joinedUpper.height, 1f)
            assertEquals(lower.width, joinedLower.width, 1f)
            assertEquals(lower.height, joinedLower.height, 1f)
            if (optics.hasMaterial) {
                assertEquals(upper, joinedUpper)
                assertEquals(lower, joinedLower)
            }
            assertEquals(joinedUpper.top - panelPadding, plate.top, 1f)
            assertEquals(joinedLower.bottom + panelPadding, plate.bottom, 1f)
            assertEquals(joinedUpper.left, plate.left, 1f)
            assertEquals(joinedUpper.right, plate.right, 1f)
        }
    }

    @Test fun `all widths fit two requested queue titles and align both joined rows`() {
        val landscape = mutableStateOf(false)
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        val count = mutableStateOf(SongsNumber.`2`)
        val titles = listOf("First upcoming title", "Second upcoming title", "Third upcoming title")
        val context = ThemePreviewContext.create(ApplicationProvider.getApplicationContext<Application>(), emptyMap(),
            ThemePreviewScene.HOME)
        compose.setContent { playerWhatsNextLayoutScenarios.AppearanceProvider {
            CompositionLocalProvider(LocalContext provides context) {
            val preset = rememberPlayerActionBarWidth(landscape = landscape.value)
            val settings = GlassSettings(enabled = mode.value != GlassAreaMode.Disabled,
                areaModes = mapOf(GlassArea.ActionButtons to mode.value))
            val layout = rememberPlayerActionToolbarLayout(settings)
            Box(Modifier.requiredWidth(320.dp)
                .height(layout.hostHeight(90.dp + playerJoinedActionPanelExtraHeight(settings)))
                .testTag("width.viewport")) {
                JoinedPlayerActionPanel(layout, landscape.value, settings, Color.Black,
                    widthPreset = preset,
                    preview = {
                        PlayerWhatsNextGlassSurface(Color.Black, settings, landscape.value,
                            drawSurface = false, widthPreset = preset) { surface ->
                            Row(surface.fillMaxWidth().height(40.dp)) {
                                PlayerWhatsNextNavigation { }
                                val pager = rememberPagerState { titles.size }
                                val pageSize = remember(pager) { PagerViewPort(count, pager) }
                                HorizontalPager(pager, Modifier.weight(1f).testTag("width.queue"),
                                    pageSize = pageSize, pageSpacing = 4.dp) { index ->
                                    BasicText(titles[index], Modifier.fillMaxWidth().testTag("width.title.$index"), maxLines = 1)
                                }
                            }
                        }
                    },
                    toolbar = {
                        PlayerActionToolbar(listOf(PlayerActionSlot("action") {}), settings = settings, layout = layout,
                            landscape = landscape.value, drawSurface = false, widthPreset = preset)
                    },
                )
            }
            }
        } }
        val margin = with(compose.density) { 12.dp.roundToPx() }
        val spacing = with(compose.density) { 4.dp.roundToPx() }
        val appearances = listOf(GlassAreaMode.Disabled, GlassAreaMode.ContourOnly, GlassAreaMode.GlassOnly)
        for (wide in listOf(false, true)) for (width in PlayerActionBarWidth.entries) for (appearance in appearances) {
            compose.runOnIdle {
                landscape.value = wide
                mode.value = appearance
                context.previewPreferences.edit().putString(playerActionBarWidthKey, width.name).apply()
            }
            assertJoinedWidth(wide, width, appearance, margin, spacing)
        }
        for (wide in listOf(false, true)) {
            compose.runOnIdle {
                landscape.value = wide
                context.previewPreferences.edit().putString(playerTimelineSizeKey, PlayerTimelineSize.Expanded.name).apply()
            }
            val viewport = bounds("width.viewport")
            val manual = bounds("player.actionPanel.joined")
            assertEquals(viewport.width, manual.width, 1f)
            compose.runOnIdle { context.previewPreferences.edit().putBoolean(playerActionBarFollowsTimelineKey, true).apply() }
            val followingExpanded = bounds("player.actionPanel.joined")
            if (wide) {
                assertEquals(viewport.left + margin, followingExpanded.left, 1f)
                assertEquals(viewport.right - margin, followingExpanded.right, 1f)
            } else {
                assertEquals(manual, followingExpanded)
            }
            compose.runOnIdle {
                context.previewPreferences.edit().putString(playerTimelineSizeKey, PlayerTimelineSize.Small.name).apply()
            }
            val followingSmall = bounds("player.actionPanel.joined")
            if (wide) assertEquals(followingExpanded, followingSmall)
            else assertEquals(manual.width * .8f, followingSmall.width, 1f)
            for (row in listOf("player.whatsNext.surface", "player.actionToolbar.material")) {
                val child = bounds(row)
                assertEquals(followingSmall.left, child.left, 1f)
                assertEquals(followingSmall.right, child.right, 1f)
            }
            compose.runOnIdle { context.previewPreferences.edit().putBoolean(playerActionBarFollowsTimelineKey, false).apply() }
            assertEquals(manual, bounds("player.actionPanel.joined"))
        }
    }

    @Test fun `landscape joined panel keeps its bottom margin even with full-height native actions`() =
        playerWhatsNextLayoutScenarios.`landscape joined panel keeps its bottom margin even with full-height native actions`()

    @Test fun `joined panel clips both rows to its shared outline`() {
        compose.setContent { playerWhatsNextLayoutScenarios.AppearanceProvider {
            val settings = GlassSettings(enabled = false)
            val layout = rememberPlayerActionToolbarLayout(settings)
            Box(Modifier.size(320.dp, 100.dp).background(Color.Black).testTag("panel.clip.root")) {
                JoinedPlayerActionPanel(layout, false, settings, Color.Black,
                    preview = { Box(Modifier.fillMaxWidth().height(32.dp).background(Color.Red).testTag("panel.clip.preview")) },
                    toolbar = { Box(Modifier.fillMaxWidth().height(32.dp).background(Color.Red).testTag("panel.clip.toolbar")) },
                )
            }
        } }
        val root = compose.onNodeWithTag("panel.clip.root")
        val outer = root.fetchSemanticsNode().boundsInRoot
        val plate = compose.onNodeWithTag("player.actionPanel.joined").fetchSemanticsNode().boundsInRoot
        val pixels = root.captureToImage().toPixelMap()
        for (tag in listOf("panel.clip.preview", "panel.clip.toolbar")) {
            val center = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center
            val y = (center.y - outer.top).toInt()
            assertEquals(tag, Color.Black, pixels[(plate.left - outer.left).toInt() - 2, y])
            assertEquals(tag, Color.Red, pixels[(plate.center.x - outer.left).toInt(), y])
        }
    }

    @Test fun `joined Glass panel restores its clip after controls settle`() {
        lateinit var elevation: GlassGroupElevation
        val owner = Any()
        compose.setContent { playerWhatsNextLayoutScenarios.AppearanceProvider {
            val settings = GlassSettings(areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.GlassOnly))
            val layout = rememberPlayerActionToolbarLayout(settings)
            Box(Modifier.size(320.dp, 100.dp).background(Color.Black).testTag("panel.clip.root")) {
                JoinedPlayerActionPanel(layout, false, settings, Color.Black,
                    preview = {
                        val rowElevation = requireNotNull(LocalGlassGroupElevation.current)
                        SideEffect { elevation = rowElevation }
                        Box(Modifier.fillMaxWidth().height(32.dp).background(Color.Red).testTag("panel.clip.preview"))
                    },
                    toolbar = { Box(Modifier.fillMaxWidth().height(32.dp)) },
                )
            }
        } }
        val root = compose.onNodeWithTag("panel.clip.root")
        val outer = root.fetchSemanticsNode().boundsInRoot
        val plate = compose.onNodeWithTag("player.actionPanel.joined").fetchSemanticsNode().boundsInRoot
        val preview = compose.onNodeWithTag("panel.clip.preview").fetchSemanticsNode().boundsInRoot
        val x = (plate.left - outer.left).toInt() - 2
        val y = (preview.center.y - outer.top).toInt()
        fun sample() = root.captureToImage().toPixelMap()[x, y]

        assertEquals(Color.Black, sample())
        compose.runOnIdle { elevation.acquire(owner) }
        assertEquals(Color.Red, sample())
        compose.runOnIdle { elevation.release(owner) }
        assertEquals(Color.Black, sample())
    }

    @Test fun `only material adds plate breathing room while native modes retain geometry and single callback`() {
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        var clicks = 0
        compose.setContent {
            playerWhatsNextLayoutScenarios.AppearanceProvider {
                val settings = GlassSettings(areaModes = mapOf(GlassArea.ActionButtons to mode.value))
                Box(Modifier.requiredWidth(320.dp).testTag("parent")) {
                    PlayerWhatsNextGlassSurface(Color.Black, settings, landscape = false, horizontalInsets = WindowInsets(0)) { surface ->
                        Row(surface.padding(horizontal = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            PlayerWhatsNextAction(R.drawable.chevron_forward, Color.White, { clicks++ }, settings = settings)
                            Box(Modifier.weight(1f).height(40.dp).testTag("queue"))
                        }
                    }
                }
            }
        }
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val parent = bounds("parent")
        val row = bounds("player.whatsNext.surface")
        assertEquals(parent.width * PlayerControlsWidthFraction, row.width, 1f)
        assertEquals(parent.center.x, row.center.x, 1f)
        val native = listOf("player.whatsNext.surface", "queue", "player.whatsNext.action").map(::bounds)
        GlassAreaMode.entries.forEach { next ->
            compose.runOnIdle { mode.value = next }
            val inset = with(compose.density) { if (next.hasMaterial) 6.dp.toPx() else 0f }
            val horizontalInset = inset / 2
            val plate = native[0]
            val queue = native[1]
            val slot = native[2]
            val expectedSlot = if (next.hasMaterial) Rect(slot.left + horizontalInset, plate.top + inset,
                slot.right + horizontalInset, plate.bottom + inset)
                else slot
            val expected = listOf(plate.copy(bottom = plate.bottom + inset * 2),
                queue.copy(left = queue.left + horizontalInset, right = queue.right - horizontalInset,
                    top = queue.top + inset, bottom = queue.bottom + inset), expectedSlot)
            assertEquals(next.name, expected, listOf("player.whatsNext.surface", "queue", "player.whatsNext.action").map(::bounds))
            val canvas = compose.onNodeWithTag("player.whatsNext.action.canvas", useUnmergedTree = true)
            val canvasSize = PlayerBottomActionCellHeight
            canvas.assertWidthIsEqualTo(canvasSize).assertHeightIsEqualTo(canvasSize)
            if (next.hasMaterial) {
                val button = canvas.fetchSemanticsNode().boundsInRoot
                val pane = bounds("player.whatsNext.surface")
                assertTrue("Button has top breathing room", button.top >= pane.top + inset)
                assertTrue("Button has bottom breathing room", button.bottom <= pane.bottom - inset)
                assertTrue("Button clears the leading rim", button.left >= pane.left + horizontalInset)
            }
            compose.onAllNodes(hasClickAction()).assertCountEquals(1)
            canvas.performTouchInput { click() }
        }
        assertEquals(GlassAreaMode.entries.size, clicks)
    }

    @Test fun `glass plate leaves horizontal pager drag to its native owner without clicking cards`() {
        lateinit var pager: PagerState
        var cardClicks = 0
        var actionClicks = 0
        compose.setContent {
            playerWhatsNextLayoutScenarios.AppearanceProvider {
                pager = rememberPagerState { 5 }
                val settings = GlassSettings()
                Box(Modifier.requiredWidth(320.dp).testTag("parent")) {
                    PlayerWhatsNextGlassSurface(Color.Black, settings, landscape = false, horizontalInsets = WindowInsets(0)) { surface ->
                        Row(surface.padding(horizontal = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            PlayerWhatsNextAction(R.drawable.play, Color.White, { actionClicks++ }, settings = settings)
                            HorizontalPager(pager, Modifier.weight(1f).height(40.dp).testTag("queue")) { index ->
                                Box(Modifier.fillMaxWidth().height(40.dp).background(Color.Blue)
                                    .clickable { cardClicks++ }.testTag("card.$index"))
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("queue").performTouchInput { swipeLeft() }
        compose.runOnIdle {
            assertTrue("Native pager must receive the drag", pager.currentPage > 0)
            assertEquals(0, cardClicks)
            assertEquals(0, actionClicks)
        }
        compose.onNodeWithTag("card.${pager.currentPage}").performTouchInput { click() }
        assertEquals(1, cardClicks)
    }

    @Test fun `upcoming plate shares toolbar edges in portrait landscape and every mode`() =
        playerWhatsNextLayoutScenarios.`upcoming plate shares toolbar edges in portrait landscape and every mode`()

    @Test fun `full material navigation slot keeps six dp between button and next artwork`() =
        playerWhatsNextLayoutScenarios.`full material navigation slot keeps six dp between button and next artwork`()

    private fun assertJoinedWidth(
        wide: Boolean,
        width: PlayerActionBarWidth,
        appearance: GlassAreaMode,
        margin: Int,
        spacing: Int,
    ) {
        val scenario = "landscape=$wide $width $appearance"
        val viewport = bounds("width.viewport")
        val plate = bounds("player.actionPanel.joined")
        val expectedWidth = when (width) {
            PlayerActionBarWidth.Small -> viewport.width * .8f
            PlayerActionBarWidth.Medium -> if (wide) viewport.width - 2 * margin else viewport.width * .9f
            PlayerActionBarWidth.Big -> if (wide) viewport.width - 2 * with(compose.density) { 8.dp.roundToPx() } else viewport.width * .93f
            PlayerActionBarWidth.Biggest -> if (wide) viewport.width - 2 * with(compose.density) { 4.dp.roundToPx() } else viewport.width * .97f
            PlayerActionBarWidth.Expanded -> viewport.width
        }
        assertEquals(scenario, expectedWidth, plate.width, 1f)
        assertJoinedContents(scenario, appearance, plate, spacing)
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun assertJoinedContents(
        scenario: String,
        appearance: GlassAreaMode,
        plate: Rect,
        spacing: Int,
    ) {
        val toolbar = if (appearance.hasMaterial) "player.actionToolbar.material" else "player.actionToolbar.native"
        for (row in listOf("player.whatsNext.surface", toolbar)) {
            val rowBounds = bounds(row)
            assertEquals(scenario, plate.left, rowBounds.left, 1f)
            assertEquals(scenario, plate.right, rowBounds.right, 1f)
        }
        val toolbarContent = bounds("player.actionToolbar.row")
        val contentInset = with(compose.density) { PlayerActionPanelHorizontalInset.roundToPx() }
        assertEquals(scenario, plate.left + contentInset, toolbarContent.left, 1f)
        assertEquals(scenario, plate.right - contentInset, toolbarContent.right, 1f)
        val queue = bounds("width.queue")
        val first = bounds("width.title.0")
        val second = bounds("width.title.1")
        assertEquals(scenario, queue.left, first.left, 1f)
        assertEquals(scenario, first.right + spacing, second.left, 1f)
        assertEquals(scenario, first.width, second.width, 1f)
        assertEquals(scenario, queue.right, second.right, 1f)
    }

}
