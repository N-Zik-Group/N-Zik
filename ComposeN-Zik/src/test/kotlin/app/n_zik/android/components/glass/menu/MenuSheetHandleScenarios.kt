package app.n_zik.android.components.glass.menu

import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.dialog.GlassDialogOverlayHost
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.glass.material.LocalSurfaceBackdropColor
import app.n_zik.android.components.glass.overlay.GlassMenuHostState
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.GlassTintSource
import app.n_zik.android.components.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.components.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.components.menu.sheet.MenuSheetDragHandle
import app.n_zik.android.components.menu.sheet.PendingLibraryItemMenu
import app.n_zik.android.components.menu.song.SongMenuSurface
import app.n_zik.android.components.theme.AppearanceMenuSheet
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.DefaultLightColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography

@OptIn(ExperimentalMaterial3Api::class)
internal class MenuSheetHandleScenarios(
    private val compose: ComposeContentTestRule,
) {

    fun `native sheet stacks content siblings below its handle`() {
        val fill = mutableStateOf(Color.Transparent)
        compose.setContent {
            key(fill.value) {
                Fixture(shared = false, direction = LayoutDirection.Ltr) {
                    CustomModalBottomSheet(
                        showSheet = true, onDismissRequest = {},
                        containerColor = fill.value,
                        contentWindowInsets = { WindowInsets(0) },
                        dragHandle = { Handle() },
                    ) {
                        Box(Modifier.fillMaxWidth().height(60.dp).testTag("sheet.first"))
                        Box(Modifier.fillMaxWidth().height(60.dp).testTag("sheet.second"))
                    }
                }
            }
        }
        for (color in listOf(Color.Transparent, Color.DarkGray)) {
            compose.runOnIdle { fill.value = color }
            settleSheetMotion()
            val handle = compose.onNodeWithTag("sheet.handle", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val first = compose.onNodeWithTag("sheet.first").fetchSemanticsNode().boundsInRoot
            val second = compose.onNodeWithTag("sheet.second").fetchSemanticsNode().boundsInRoot
            assertTrue("Handle stays above all content for $color", handle.bottom <= first.top + .5f)
            assertEquals("Content siblings stack without overlap for $color", first.bottom, second.top, .5f)
            assertEquals("First child keeps its requested height for $color", 60f, first.height, .5f)
            assertEquals("Second child keeps its requested height for $color", 60f, second.height, .5f)
            assertEquals("Content fills the native sheet width for $color", 360f, first.width, .5f)
            assertEquals("Content siblings share the same width for $color", first.width, second.width, .5f)
        }
    }

    fun assertCustomModalPresentation(shared: Boolean) {
        val scenario = mutableStateOf(LayoutDirection.Ltr to Color.Transparent)
        lateinit var host: GlassMenuHostState
        lateinit var sheetState: SheetState
        compose.setContent {
            key(scenario.value) {
                var visible by remember { mutableStateOf(false) }
                Fixture(shared, scenario.value.first, onHost = { host = it }) {
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                    Text("Open sheet", Modifier.clickable { visible = true })
                    CustomModalBottomSheet(
                        showSheet = visible, onDismissRequest = { visible = false },
                        sheetState = sheetState,
                        shape = RoundedCornerShape(32.dp),
                        containerColor = scenario.value.second,
                        contentWindowInsets = { WindowInsets(0) },
                        dragHandle = { Handle() },
                    ) { Body() }
                }
            }
        }
        for (direction in LayoutDirection.entries) for (color in listOf(Color.Transparent, Color.DarkGray)) {
            compose.runOnIdle { scenario.value = direction to color }
            compose.onNodeWithText("Open sheet").performClick()
            settleSheetMotion()
            compose.runOnIdle {
                assertEquals("Sheet must finish entering before measurement", SheetValue.Expanded, sheetState.currentValue)
                assertEquals("Fixture must exercise the requested sheet host", shared, host.dialogs.hasDialogs)
            }
            assertCenteredHandle("shared=$shared direction=$direction color=$color offset=${sheetState.requireOffset()}")
            // The white content reaches the physical lower corners of the supplied
            // all-rounded sheet only when its actual clipping shape is normalized.
            val bodyNode = compose.onNodeWithTag("sheet.body")
            val pixels = if (shared) {
                // Shared overlays carry dialog semantics but draw in the activity.
                val scene = compose.onNodeWithTag("sheet.scene")
                val sceneBounds = scene.fetchSemanticsNode().boundsInRoot
                val bodyBounds = bodyNode.fetchSemanticsNode().boundsInRoot
                scene.captureToImage().toPixelMap(
                    startX = (bodyBounds.left - sceneBounds.left).roundToInt(),
                    startY = (bodyBounds.top - sceneBounds.top).roundToInt(),
                    width = bodyBounds.width.roundToInt(), height = bodyBounds.height.roundToInt(),
                )
            } else bodyNode.captureToImage().toPixelMap()
            for (x in listOf(1, pixels.width - 2)) {
                val corner = pixels[x, pixels.height - 2]
                assertTrue("Square lower corner shared=$shared direction=$direction color=$color: $corner",
                    corner.red > .95f && corner.green > .95f && corner.blue > .95f)
            }
            val handle = hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)
            compose.onAllNodes(handle).assertCountEquals(1)
            if (color == Color.Transparent) compose.onNode(handle).performSemanticsAction(SemanticsActions.Dismiss) { it() }
            else compose.onNode(handle).performClick()
            settleSheetMotion()
            compose.runOnIdle { assertEquals(SheetValue.Hidden, sheetState.currentValue) }
            compose.onNodeWithTag("sheet.body").assertDoesNotExist()
        }
    }

    fun `native handle retains accessible expand collapse and dismiss actions`() {
        lateinit var state: SheetState
        var dismissals = 0
        compose.setContent {
            var visible by remember { mutableStateOf(true) }
            Fixture(shared = false, direction = LayoutDirection.Ltr) {
                state = rememberModalBottomSheetState(skipPartiallyExpanded = false)
                CustomModalBottomSheet(
                    showSheet = visible, onDismissRequest = { dismissals++; visible = false },
                    sheetState = state, containerColor = Color.DarkGray,
                    contentWindowInsets = { WindowInsets(0) }, dragHandle = { Handle() },
                ) { Box(Modifier.fillMaxWidth().height(500.dp).background(Color.White)) }
            }
        }
        settleSheetMotion()
        compose.runOnIdle { assertEquals(SheetValue.PartiallyExpanded, state.currentValue) }
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
            .performSemanticsAction(SemanticsActions.Expand) { it() }
        settleSheetMotion()
        compose.runOnIdle { assertEquals(SheetValue.Expanded, state.currentValue) }
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
            .performSemanticsAction(SemanticsActions.Collapse) { it() }
        settleSheetMotion()
        compose.runOnIdle { assertEquals(SheetValue.PartiallyExpanded, state.currentValue) }
        compose.onNode(hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss) { it() }
        settleSheetMotion()
        compose.runOnIdle {
            assertEquals(SheetValue.Hidden, state.currentValue)
            assertEquals(1, dismissals)
        }
    }

    fun assertVisibleContentHandleActions(shared: Boolean) {
        lateinit var state: SheetState
        var dismissals = 0
        compose.setContent {
            var visible by remember { mutableStateOf(true) }
            Fixture(shared = shared, direction = LayoutDirection.Ltr) {
                state = rememberModalBottomSheetState(skipPartiallyExpanded = false)
                val onDismiss = { dismissals++; visible = false }
                val content: @Composable ColumnScope.() -> Unit = {
                    MenuSheetDragHandle()
                    Box(Modifier.fillMaxWidth().height(500.dp))
                }
                if (shared) GlassMenuSheet(visible, onDismiss, state, content = content)
                else AppearanceMenuSheet(visible, onDismiss, state, content = content)
            }
        }
        settleSheetMotion()
        compose.runOnIdle { assertEquals(SheetValue.PartiallyExpanded, state.currentValue) }
        val handle = hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)
        compose.onAllNodes(handle).assertCountEquals(1)
        assertTrue(compose.onNode(handle).fetchSemanticsNode().size.height > 0)
        compose.onNode(handle).performSemanticsAction(SemanticsActions.Expand) { it() }
        settleSheetMotion()
        compose.runOnIdle { assertEquals(SheetValue.Expanded, state.currentValue) }
        compose.onNode(handle).performSemanticsAction(SemanticsActions.Collapse) { it() }
        settleSheetMotion()
        compose.runOnIdle { assertEquals(SheetValue.PartiallyExpanded, state.currentValue) }
        compose.onNode(handle).performSemanticsAction(SemanticsActions.Dismiss) { it() }
        settleSheetMotion()
        compose.runOnIdle {
            assertEquals(SheetValue.Hidden, state.currentValue)
            assertEquals(1, dismissals)
        }
    }

    fun settleSheetMotion() {
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    fun `height limited shared sheet centers its manual handle in both directions`() {
        val direction = mutableStateOf(LayoutDirection.Ltr)
        compose.setContent {
            key(direction.value) {
                Fixture(shared = true, direction = direction.value) {
                    SharedGlassMenuSheet(
                        showSheet = true, onDismissRequest = {},
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        maxSheetHeight = 124.dp,
                        shape = RoundedCornerShape(32.dp),
                        dragHandle = { Handle() },
                    ) { Body() }
                }
            }
        }
        for (layout in LayoutDirection.entries) {
            compose.runOnIdle { direction.value = layout }
            compose.waitForIdle()
            assertCenteredHandle()
            val handle = compose.onNodeWithTag("sheet.handle", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val body = compose.onNodeWithTag("sheet.body").fetchSemanticsNode().boundsInRoot
            assertTrue("Height cap includes the manual handle", body.bottom - handle.top <= 124.5f)
            compose.onAllNodes(hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
                .assertCountEquals(1)
        }
    }

    private fun assertCenteredHandle(scenario: String = "shared height limited") {
        val handleNode = compose.onNodeWithTag("sheet.handle", useUnmergedTree = true).fetchSemanticsNode()
        val bodyNode = compose.onNodeWithTag("sheet.body").fetchSemanticsNode()
        val handle = handleNode.boundsInRoot
        val body = bodyNode.boundsInRoot
        val context = "$scenario handle=$handle raw=${handleNode.size}@${handleNode.positionInRoot} " +
            "body=$body raw=${bodyNode.size}@${bodyNode.positionInRoot}"
        assertTrue("Handle must have visible bounds: $context", handle.width > 0f && handle.height > 0f)
        assertTrue("Sheet content must have visible bounds: $context", body.width > 100f && body.height > 100f)
        assertEquals("Handle is centered against full sheet width", body.center.x, handle.center.x, .5f)
        assertTrue("Handle remains above the sheet content", handle.bottom <= body.top + .5f)
    }

    fun `common handle stays centered and visible on light and dark surfaces in both directions`() {
        val scenario = mutableStateOf(LayoutDirection.Ltr to DefaultDarkColorPalette)
        compose.setContent {
            val (direction, palette) = scenario.value
            val shape = RoundedCornerShape(32.dp)
            CompositionLocalProvider(
                LocalLayoutDirection provides direction,
                LocalAppearance provides Appearance(palette, Typography.fallback, shape, shape, shape),
            ) {
                Column(Modifier.width(300.dp).background(palette.background1).testTag("handle.container")) {
                    MenuSheetDragHandle()
                }
            }
        }
        for (layout in LayoutDirection.entries) for (palette in listOf(DefaultDarkColorPalette, DefaultLightColorPalette)) {
            compose.runOnIdle { scenario.value = layout to palette }
            val pixels = compose.onNodeWithTag("handle.container").captureToImage().toPixelMap()
            val ink = if (palette.isDark) Color.White else palette.text
            val visible = (0 until pixels.width).filter { x ->
                (0 until pixels.height).any { y -> pixels[x, y].toArgb() == ink.toArgb() }
            }
            assertTrue("Handle must remain visible", visible.isNotEmpty())
            assertEquals("Handle is centered in $layout", (pixels.width - 1) / 2f,
                (visible.first() + visible.last()) / 2f, .5f)
        }
    }

    fun `light media menu handle stays visible on an opaque black custom glass film`() {
        compose.setContent {
            val shape = RoundedCornerShape(32.dp)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    DefaultLightColorPalette, Typography.fallback, shape, shape, shape,
                ),
                LocalGlassPreviewSettings provides GlassSettings(
                    source = GlassTintSource.Custom,
                    customColor = Color.Black.toArgb(),
                    tintStrength = 1f,
                    film = 1f,
                    rim = 0f,
                ),
            ) {
                Box(Modifier.width(300.dp).testTag("media.menu")) {
                    SongMenuSurface(header = { MenuMediaHeaderDragHandle() }, content = {})
                }
            }
        }
        val pixels = compose.onNodeWithTag("media.menu").captureToImage().toPixelMap()
        val barY = (0 until pixels.height).first { y ->
            pixels[pixels.width / 2, y].toArgb() == Color.White.toArgb()
        }
        assertEquals(Color.Black.toArgb(), pixels[pixels.width / 4, barY].toArgb())
    }

    fun `light pending library menu handle contrasts with its unpainted glass underlay`() {
        compose.setContent {
            val shape = RoundedCornerShape(32.dp)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    DefaultLightColorPalette, Typography.fallback, shape, shape, shape,
                ),
                LocalGlassPreviewSettings provides GlassSettings(
                    enabled = true, quality = GlassQuality.Performance, rim = 0f,
                ),
                LocalSurfaceBackdropColor provides Color.Black,
            ) {
                Box(Modifier.width(300.dp).background(Color.Black).testTag("pending.menu")) {
                    PendingLibraryItemMenu()
                }
            }
        }
        val pixels = compose.onNodeWithTag("pending.menu").captureToImage().toPixelMap()
        assertEquals(Color.White.toArgb(), pixels[pixels.width / 2, 20].toArgb())
        assertEquals(Color.Black.toArgb(), pixels[pixels.width / 4, 20].toArgb())
    }

    @Composable private fun Handle() {
        Box(Modifier.size(40.dp, 4.dp).background(Color.Magenta).testTag("sheet.handle"))
    }

    @Composable fun Body() {
        Box(Modifier.fillMaxWidth().height(120.dp).background(Color.White).testTag("sheet.body"))
    }

    @Composable fun Fixture(
        shared: Boolean,
        direction: LayoutDirection,
        onHost: (GlassMenuHostState) -> Unit = {},
        content: @Composable () -> Unit,
    ) {
        val shape = RoundedCornerShape(32.dp)
        val root = LocalView.current.rootView
        val backdrop = rememberCanvasBackdrop { drawRect(Color.Black) }
        val host = remember(root, backdrop) {
            GlassMenuHostState().apply {
                this.backdrop = backdrop
                dialogs.windowRoot = root
            }
        }
        onHost(host)
        val settings = GlassSettings(film = 0f, blur = 0f, vibrancy = 0f,
            depth = 0f, amount = 0f, rim = 0f)
        CompositionLocalProvider(
            LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape),
            LocalGlassPreviewSettings provides settings,
            LocalGlassMenuHost provides if (shared) host else null,
            LocalGlassBackdrop provides backdrop,
            LocalLayoutDirection provides direction,
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black).testTag("sheet.scene")) {
                content()
                if (shared) GlassDialogOverlayHost(host)
            }
        }
    }
}
