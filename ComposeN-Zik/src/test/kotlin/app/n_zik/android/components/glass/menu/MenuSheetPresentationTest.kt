package app.n_zik.android.components.glass.menu

import kotlin.math.roundToInt
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.components.glass.overlay.GlassMenuHostState
import app.n_zik.android.components.glass.overlay.GlassOverlayHost
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.components.menu.dropdown.GlassDropdownMenu
import app.n_zik.android.components.menu.sheet.MenuDragHandleBar
import app.n_zik.android.components.menu.sheet.straightBottomMenuShape
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class, qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MenuSheetPresentationTest {
    private val menuSheetHandleScenarios by lazy { MenuSheetHandleScenarios(compose) }

    @get:Rule val compose = createComposeRule()

    @Test fun `queue and menu handle corners follow live UI roundness at constant size`() {
        var radius by mutableStateOf(0.dp)
        compose.setContent {
            val square = RoundedCornerShape(0.dp)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    DefaultDarkColorPalette, Typography.fallback, square, RoundedCornerShape(radius), square,
                ),
            ) {
                Box(Modifier.background(Color.Black).testTag("handle.bar")) {
                    MenuDragHandleBar(Color.White)
                }
            }
        }
        val bar = compose.onNodeWithTag("handle.bar")
        val flat = bar.captureToImage().toPixelMap()
        assertEquals(40, flat.width)
        assertEquals(4, flat.height)
        assertEquals(Color.White, flat[0, 0])
        compose.runOnIdle { radius = 48.dp }
        val rounded = bar.captureToImage().toPixelMap()
        assertEquals(flat.width, rounded.width)
        assertEquals(flat.height, rounded.height)
        assertTrue(rounded[0, 0].red < 0.9f)
        assertTrue(rounded[rounded.width - 1, rounded.height - 1].red < 0.9f)
        assertEquals(Color.White, rounded[rounded.width / 2, rounded.height / 2])
    }

    @Test fun `menu normalization preserves asymmetric and percentage upper corners in both directions`() {
        val size = Size(240f, 160f)
        val density = Density(1f)
        for (source in listOf(
            RoundedCornerShape(topStart = 12.dp, topEnd = 28.dp, bottomStart = 18.dp, bottomEnd = 32.dp),
            RoundedCornerShape(topStartPercent = 15, topEndPercent = 25, bottomStartPercent = 20, bottomEndPercent = 30),
        )) {
            val normalized = straightBottomMenuShape(source) as CornerBasedShape
            assertEquals(source.topStart, normalized.topStart)
            assertEquals(source.topEnd, normalized.topEnd)
            for (direction in LayoutDirection.entries) {
                val original = (source.createOutline(size, direction, density) as Outline.Rounded).roundRect
                val menu = (normalized.createOutline(size, direction, density) as Outline.Rounded).roundRect
                assertEquals(original.topLeftCornerRadius, menu.topLeftCornerRadius)
                assertEquals(original.topRightCornerRadius, menu.topRightCornerRadius)
                assertEquals(0f, menu.bottomLeftCornerRadius.x, 0f)
                assertEquals(0f, menu.bottomRightCornerRadius.x, 0f)
            }
        }
    }

    @Test fun `custom modal shared sheet centers handle and keeps lower corners square`() =
        menuSheetHandleScenarios.assertCustomModalPresentation(shared = true)

    @Test fun `custom modal native sheet centers handle and keeps lower corners square`() =
        menuSheetHandleScenarios.assertCustomModalPresentation(shared = false)

    @Test fun `native sheet stacks content siblings below its handle`() =
        menuSheetHandleScenarios.`native sheet stacks content siblings below its handle`()

    @Test fun `native glass film and open bottom rim follow changing bottom insets`() {
        val bottomInset = mutableStateOf(0)
        lateinit var sheetState: SheetState
        lateinit var nativeView: View
        compose.setContent {
            menuSheetHandleScenarios.Fixture(shared = false, direction = LayoutDirection.Ltr) {
                CompositionLocalProvider(LocalGlassPreviewSettings provides GlassSettings(
                    film = 1f, tintStrength = 0f, blur = 0f, vibrancy = 0f,
                    depth = 0f, amount = 0f, rim = 1f,
                )) {
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                    CustomModalBottomSheet(
                        showSheet = true, onDismissRequest = {}, sheetState = sheetState,
                        shape = RoundedCornerShape(32.dp), containerColor = Color.DarkGray,
                        scrimColor = Color.Transparent, dragHandle = null,
                        contentWindowInsets = { WindowInsets(bottom = bottomInset.value) },
                    ) {
                        nativeView = LocalView.current
                        // Transparent content exposes the actual native material and its rim.
                        Box(Modifier.fillMaxWidth().height(120.dp).testTag("sheet.material.body"))
                    }
                }
            }
        }
        var restingTop = Float.NaN
        // Exercise navigation-bar padding, a larger IME inset, and keyboard dismissal
        // without recreating the sheet or its material.
        for (inset in listOf(0, 32, 96, 0)) {
            compose.runOnIdle { bottomInset.value = inset }
            menuSheetHandleScenarios.settleSheetMotion()
            compose.runOnIdle { assertEquals(SheetValue.Expanded, sheetState.currentValue) }
            val body = compose.onNodeWithTag("sheet.material.body").fetchSemanticsNode().boundsInRoot
            // Select the native window root, not the activity root or the caller's
            // modifier: the material must move with the native sheet's offset.
            val root = compose.onNode(isRoot() and hasAnyDescendant(hasTestTag("sheet.material.body")),
                useUnmergedTree = true)
            val rootBounds = root.fetchSemanticsNode().boundsInRoot
            // Draw the dialog's own Compose view. A root semantics screenshot can
            // resolve the activity surface instead of the separate native window.
            val bitmap = compose.runOnIdle {
                Bitmap.createBitmap(nativeView.width, nativeView.height, Bitmap.Config.ARGB_8888).also {
                    nativeView.draw(Canvas(it))
                }
            }
            val pixels = bitmap.asImageBitmap().toPixelMap()
            val left = (body.left - rootBounds.left).roundToInt()
            val right = (body.right - rootBounds.left).roundToInt() - 1
            val top = (body.top - rootBounds.top).roundToInt()
            val bottom = (body.bottom - rootBounds.top).roundToInt() + inset
            val center = (left + right) / 2
            val context = "inset=$inset body=$body root=$rootBounds"
            if (restingTop.isNaN()) restingTop = body.top
            assertEquals("Body stays 120dp tall: $context", 120f, body.height, .5f)
            assertEquals("Sheet moves up with its padding: $context", restingTop - inset, body.top, .5f)
            assertEquals("Material reaches the native window bottom: $context", pixels.height, bottom)

            fun brightness(x: Int, y: Int): Float = pixels[x, y].let {
                (it.red + it.green + it.blue) / 3f * it.alpha
            }
            val film = brightness(center, top + 60)
            assertTrue("Native film is visibly painted: $context", film > .05f)
            assertTrue("Material does not leak at the window top: $context", brightness(center, 0) < .01f)
            assertTrue("Material starts at the moving sheet: $context", brightness(center, top - 3) < .01f)
            assertTrue("Upper left remains rounded: $context", brightness(left + 2, top + 2) < .01f)
            assertTrue("Upper right remains rounded: $context", brightness(right - 2, top + 2) < .01f)
            assertTrue("Top rim is visible: $context", brightness(center, top) > film + .1f)
            for (x in listOf(left, right)) {
                assertTrue("Side rim is visible at x=$x: $context", brightness(x, top + 60) > film + .1f)
                assertEquals("Lower corners retain film at x=$x: $context", film, brightness(x, bottom - 1), .02f)
            }
            assertEquals("Film covers the bottom inset: $context", film, brightness(center, bottom - 2), .02f)
            assertEquals("No horizontal bottom rim: $context", film, brightness(center, bottom - 1), .02f)
            if (inset > 0) {
                val paddingMiddle = bottom - inset / 2
                assertEquals("Film fills inset interior: $context", film, brightness(center, paddingMiddle), .02f)
                assertTrue("Side rim extends through inset: $context", brightness(left, paddingMiddle) > film + .1f)
            }
        }
    }

    @Test fun `native handle retains accessible expand collapse and dismiss actions`() =
        menuSheetHandleScenarios.`native handle retains accessible expand collapse and dismiss actions`()

    @Test fun `glass menu exposes one accessible handle on the original bar`() =
        menuSheetHandleScenarios.assertVisibleContentHandleActions(shared = true)

    @Test fun `native menu exposes one accessible handle on the original bar`() =
        menuSheetHandleScenarios.assertVisibleContentHandleActions(shared = false)

    @Test fun `height limited shared sheet centers its manual handle in both directions`() =
        menuSheetHandleScenarios.`height limited shared sheet centers its manual handle in both directions`()

    @Test fun `common handle stays centered and visible on light and dark surfaces in both directions`() =
        menuSheetHandleScenarios.`common handle stays centered and visible on light and dark surfaces in both directions`()

    @Test fun `light media menu handle stays visible on an opaque black custom glass film`() =
        menuSheetHandleScenarios.`light media menu handle stays visible on an opaque black custom glass film`()

    @Test fun `light pending library menu handle contrasts with its unpainted glass underlay`() =
        menuSheetHandleScenarios.`light pending library menu handle contrasts with its unpainted glass underlay`()

    @Test fun `floating dropdowns preserve lower corners in both native and shared hosts`() {
        val shared = mutableStateOf(false)
        lateinit var host: GlassMenuHostState
        compose.setContent {
            key(shared.value) {
                menuSheetHandleScenarios.Fixture(shared.value, LayoutDirection.Ltr, onHost = { host = it }) {
                    Box {
                        GlassDropdownMenu(
                            expanded = true, onDismissRequest = {}, containerColor = Color.DarkGray,
                            shape = RoundedCornerShape(32.dp),
                        ) {
                            Box(Modifier.size(200.dp, 100.dp).background(Color.White).testTag("dropdown.body"))
                        }
                    }
                    if (shared.value) GlassOverlayHost(host)
                }
            }
        }
        for (useShared in listOf(false, true)) {
            compose.runOnIdle { shared.value = useShared }
            compose.waitForIdle()
            if (useShared) compose.runOnIdle {
                val shape = requireNotNull(host.entry).shape as CornerBasedShape
                assertEquals(32f, shape.bottomStart.toPx(Size(200f, 100f), Density(1f)), 0f)
                assertEquals(32f, shape.bottomEnd.toPx(Size(200f, 100f), Density(1f)), 0f)
            }
            val body = compose.onNodeWithTag("dropdown.body")
            val pixels = if (useShared) {
                val scene = compose.onNodeWithTag("sheet.scene")
                val sceneBounds = scene.fetchSemanticsNode().boundsInRoot
                val bounds = body.fetchSemanticsNode().boundsInRoot
                scene.captureToImage().toPixelMap(
                    startX = (bounds.left - sceneBounds.left).roundToInt(),
                    startY = (bounds.top - sceneBounds.top).roundToInt(),
                    width = bounds.width.roundToInt(), height = bounds.height.roundToInt(),
                )
            } else body.captureToImage().toPixelMap()
            for (x in listOf(1, pixels.width - 2)) {
                assertTrue("Dropdown lower corner stays clipped to its round shape shared=$useShared",
                    pixels[x, pixels.height - 2].red < .1f)
            }
        }
    }

}
