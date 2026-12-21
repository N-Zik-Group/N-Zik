package app.n_zik.android.components.glass.queue

import android.app.Application
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.R
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.GlassTintSource
import app.n_zik.android.components.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.components.glass.controls.explicitBadgeIconId
import app.n_zik.android.components.glass.controls.glassChipBackground
import app.n_zik.android.components.glass.controls.glassExplicitBadgeBackground
import app.n_zik.android.components.glass.policy.glassEnabledKey
import app.n_zik.android.components.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.material.glassSwipeActionBackground
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.navigation.header.TabToolBar
import app.n_zik.android.components.settings.ui.ToolbarAction
import app.n_zik.android.components.settings.ui.ToolbarSurface
import app.n_zik.android.components.tab.toolbar.Icon
import app.n_zik.android.ui.screens.player.queue.QueueToolBar
import app.n_zik.android.ui.screens.player.queue.QueueToolBarState
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography
import app.n_zik.android.core.settings.preferences

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassQueueSurfaceTest {
    private val glassQueueLayerScenarios by lazy { GlassQueueLayerScenarios(compose) }

    @get:Rule val compose = createComposeRule()

    @Test fun `queue player source retains real player objects beneath the live native scrim`() =
        glassQueueLayerScenarios.`queue player source retains real player objects beneath the live native scrim`()

    @Test fun `queue mini and row sources retain the native panel beneath the translucent list`() =
        glassQueueLayerScenarios.`queue mini and row sources retain the native panel beneath the translucent list`()

    @Test fun `queue panel rim follows every Menus area mode independently of clear film`() {
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
            )) {
                Box(Modifier.background(Color.Black)) {
                    Box(Modifier.size(64.dp).testTag("panel").glassQueuePanelBackground(
                        Color.Black, shape, GlassSettings(film = 0f, rim = 1f,
                            areaModes = mapOf(GlassArea.Menus to mode.value))))
                }
            }
        }
        for (value in GlassAreaMode.entries) {
            compose.runOnIdle { mode.value = value }
            val pixels = compose.onNodeWithTag("panel").captureToImage().toPixelMap()
            var bright = false
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                if (color.red > .05f || color.green > .05f || color.blue > .05f) bright = true
            }
            assertEquals("Rim mode $value", value.hasContour, bright)
            glassQueueLayerScenarios.assertColorClose(Color.Black, pixels[pixels.width / 2, pixels.height / 2])
            glassQueueLayerScenarios.assertColorClose(Color.Black, pixels[pixels.width / 2, pixels.height - 1])
        }
    }

    @Test fun `outer queue toolbar contour follows Menus mode and omits the physical bottom rim`() {
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        val enabled = mutableStateOf(true)
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
            )) {
                val settings = GlassSettings(enabled = enabled.value, quality = GlassQuality.Performance,
                    film = 1f, rim = 1f, areaModes = mapOf(GlassArea.Menus to mode.value))
                GlassQueuePanel(Modifier.size(120.dp, 80.dp), settings) {
                    GlassQueueToolbar(Modifier.size(120.dp, 80.dp).testTag("outer_toolbar"),
                        settings, systemBottomInset = 24.dp) { }
                }
            }
        }
        fun pixels() = compose.onNodeWithTag("outer_toolbar").captureToImage().toPixelMap()
        for (value in GlassAreaMode.entries) {
            compose.runOnIdle { mode.value = value }
            val image = pixels()
            val x = image.width / 2
            val fill = image[x, image.height / 2]
            val top = image[x, 0]
            assertEquals("Outer toolbar contour in $value", value.hasContour,
                top.red > fill.red + .05f || top.green > fill.green + .05f || top.blue > fill.blue + .05f)
            glassQueueLayerScenarios.assertColorClose(fill, image[x, image.height - 1])
            glassQueueLayerScenarios.assertColorClose(fill, image[x, image.height - 4])
        }
        compose.runOnIdle { mode.value = GlassAreaMode.GlassAndContour; enabled.value = false }
        val off = pixels()
        glassQueueLayerScenarios.assertColorClose(DefaultDarkColorPalette.background1, off[off.width / 2, 0])
        glassQueueLayerScenarios.assertColorClose(DefaultDarkColorPalette.background1, off[off.width / 2, off.height - 1])
    }

    @Test fun `only current queue row and revealed swipe use Glass over the native queue fill`() =
        glassQueueLayerScenarios.`only current queue row and revealed swipe use Glass over the native queue fill`()

    @Test fun `queue mini remains painted above the fixed toolbar with Glass on and off`() =
        glassQueueLayerScenarios.`queue mini remains painted above the fixed toolbar with Glass on and off`()

    @Test fun `queue backgrounds preserve exact native fills across Glass film and live palettes`() =
        glassQueueLayerScenarios.`queue backgrounds preserve exact native fills across Glass film and live palettes`()

    @Test fun `Modern transparency and Essential opaque native fills survive Glass over contrasting underlays`() =
        glassQueueLayerScenarios.`Modern transparency and Essential opaque native fills survive Glass over contrasting underlays`()

    @Test fun `queue keeps native rows while explicit badge matches standalone in every action mode`() {
        val enabled = mutableStateOf(false)
        val mode = mutableStateOf(GlassAreaMode.GlassAndContour)
        var badge = 0
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            val settings = GlassSettings(enabled = enabled.value, source = GlassTintSource.Custom,
                customColor = 0xFF00FF00.toInt(), film = .5f, rim = 1f,
                areaModes = mapOf(GlassArea.ActionButtons to mode.value))
            CompositionLocalProvider(LocalAppearance provides Appearance(
                DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
            )) {
                Column {
                    NativeQueueRows(settings) {
                        badge = explicitBadgeIconId(settings)
                        Column(Modifier.testTag("rows").background(Color.Blue)) {
                            Box(Modifier.size(64.dp, 24.dp).glassNowPlayingRow(Color.Transparent,
                                Color.Red.copy(alpha = .25f), shape, settings))
                            Box(Modifier.size(64.dp, 24.dp).glassChipBackground(Color.Red.copy(alpha = .3f), shape, settings))
                            Box(Modifier.size(64.dp, 24.dp).glassSwipeActionBackground(Color.Red, shape,
                                isRevealed = true, settings = settings, backdropColor = Color.Blue))
                            Box(Modifier.size(64.dp, 24.dp).testTag("queue.explicit")
                                .glassExplicitBadgeBackground(settings))
                        }
                    }
                    Box(Modifier.background(Color.Blue)) {
                        Box(Modifier.size(64.dp, 24.dp).testTag("standalone.explicit")
                            .glassExplicitBadgeBackground(settings))
                    }
                }
            }
        }
        val native = compose.onNodeWithTag("rows").captureToImage().toPixelMap()
        val nativeBadge = compose.onNodeWithTag("queue.explicit").captureToImage().toPixelMap()
        val unchangedRowsHeight = native.height * 3 / 4
        for (value in GlassAreaMode.entries) {
            compose.runOnIdle { enabled.value = true; mode.value = value }
            val rows = compose.onNodeWithTag("rows").captureToImage().toPixelMap()
            for (y in 0 until unchangedRowsHeight) for (x in 0 until native.width)
                assertEquals("Native queue row in $value at $x,$y", native[x, y], rows[x, y])
            val actual = compose.onNodeWithTag("queue.explicit").captureToImage().toPixelMap()
            val reference = compose.onNodeWithTag("standalone.explicit").captureToImage().toPixelMap()
            var changed = false
            for (y in 0 until actual.height) for (x in 0 until actual.width) {
                assertEquals("Explicit surface parity in $value at $x,$y", reference[x, y], actual[x, y])
                if (actual[x, y] != nativeBadge[x, y]) changed = true
            }
            assertEquals("Explicit surface follows $value", value != GlassAreaMode.Disabled, changed)
            val center = actual[actual.width / 2, actual.height / 2]
            assertEquals("Only material changes the badge film in $value", value.hasMaterial,
                center != nativeBadge[nativeBadge.width / 2, nativeBadge.height / 2])
            compose.runOnIdle {
                assertEquals(if (value == GlassAreaMode.Disabled) R.drawable.explicit
                    else R.drawable.explicit_glass_glyph, badge)
            }
            compose.onAllNodes(hasClickAction()).assertCountEquals(0)
        }
        compose.runOnIdle { enabled.value = false }
        val restored = compose.onNodeWithTag("rows").captureToImage().toPixelMap()
        for (y in 0 until native.height) for (x in 0 until native.width)
            assertEquals(native[x, y], restored[x, y])
        compose.runOnIdle { assertEquals(R.drawable.explicit, badge) }
    }

    @Test fun `hosted and standalone queue preserve the same single native fill in every Menus mode`() =
        glassQueueLayerScenarios.`hosted and standalone queue preserve the same single native fill in every Menus mode`()

    @Test fun `radio filters sample the queue fill without changing song row policy`() {
        var chipUsesFill = false
        var rowsStayNative = false
        compose.setContent {
            NativeQueueRows(GlassSettings(enabled = true)) {
                val fill = rememberQueueRowGlassBackdrop(Color.Black, GlassSettings(enabled = true))
                CompositionLocalProvider(LocalQueueRowBackdrop provides fill) {
                    QueueFilterSurface {
                        chipUsesFill = !LocalNativeQueueRows.current && LocalGlassContainerBackdrop.current === fill
                    }
                    rowsStayNative = LocalNativeQueueRows.current
                }
            }
        }
        compose.runOnIdle {
            assertTrue(chipUsesFill)
            assertTrue(rowsStayNative)
        }
    }

    @Test fun `master changes retain queue state and row policy does not disable menu settings or fixed siblings`() {
        ApplicationProvider.getApplicationContext<Application>()
            .preferences.edit().putBoolean(glassEnabledKey, true).commit()
        val enabled = mutableStateOf(false)
        var creations = 0
        var remembered = 0
        var queuePolicy = false
        var siblingPolicy = true
        var menuGlassEnabled = false
        compose.setContent {
            NativeQueueRows(GlassSettings(enabled = enabled.value)) {
                remembered = remember { ++creations }
                queuePolicy = LocalNativeQueueRows.current
                // Menu hosts still read the real settings; the row scope never overrides the store.
                menuGlassEnabled = rememberGlassSettings().enabled
            }
            siblingPolicy = LocalNativeQueueRows.current
        }
        compose.runOnIdle {
            assertEquals(1, remembered)
            assertFalse(queuePolicy)
            enabled.value = true
        }
        compose.runOnIdle {
            assertEquals(1, remembered)
            assertTrue(queuePolicy)
            assertFalse(siblingPolicy)
            assertTrue(menuGlassEnabled)
            enabled.value = false
        }
        compose.runOnIdle {
            assertEquals(1, creations)
            assertFalse(queuePolicy)
        }
    }

    @Test fun `mini receives the list recording without the overlay and escapes native row policy`() =
        glassQueueLayerScenarios.`mini receives the list recording without the overlay and escapes native row policy`()

    @Test fun `queue sampling stays live while the list is scrolling`() =
        glassQueueLayerScenarios.`queue sampling stays live while the list is scrolling`()

    @Test fun `queue toolbar material follows its scoped menu setting`() {
        val modes = GlassAreaMode.entries
        for (menuMode in modes) for (actionMode in modes) {
            val settings = GlassSettings(areaModes = mapOf(GlassArea.Menus to menuMode,
                GlassArea.ActionButtons to actionMode))
            assertEquals(menuMode.hasMaterial, queueToolbarUsesGlassMaterial(settings))
        }
        assertFalse(queueToolbarUsesGlassMaterial(GlassSettings(enabled = false)))
    }

    @Test
    @Config(qualifiers = "land")
    fun `real queue toolbar reserves navigation once in Normal and Glass`() {
        val settings = mutableStateOf(GlassSettings(quality = GlassQuality.Performance))
        lateinit var view: View
        var observedNavigationInset = -1
        var extraToolbarInset = (-1).dp
        var materialOwnsInset = true
        var nativeHeightPx = 0f
        QueueToolBarState.reset()
        glassQueueLayerScenarios.setAppearanceContent {
            view = LocalView.current
            val density = LocalDensity.current
            observedNavigationInset = WindowInsets.navigationBars.getBottom(density)
            materialOwnsInset = usesQueueToolbarGlass(settings.value)
            nativeHeightPx = with(density) { 60.dp.toPx() }
            CompositionLocalProvider(LocalGlassPreviewSettings provides settings.value) {
                extraToolbarInset = queueToolbarBottomInset()
                Box(Modifier.size(300.dp, 160.dp).testTag("native.queue.viewport")) {
                    val hostInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)
                    GlassQueuePanel(Modifier.fillMaxSize().windowInsetsPadding(hostInsets), settings.value) {
                        QueueToolBar(Modifier.align(Alignment.BottomCenter).testTag("native.queue.toolbar"))
                    }
                }
            }
        }
        for (enabled in listOf(false, true)) for (mode in GlassAreaMode.entries) {
            for (insetPx in listOf(48, 24, 0)) {
                compose.runOnIdle {
                    settings.value = settings.value.copy(enabled = enabled, areaModes = mapOf(GlassArea.Menus to mode))
                    ViewCompat.dispatchApplyWindowInsets(view, WindowInsetsCompat.Builder()
                        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, insetPx))
                        .setVisible(WindowInsetsCompat.Type.navigationBars(), insetPx > 0)
                        .build())
                }
                compose.runOnIdle {
                    assertEquals(insetPx, observedNavigationInset)
                    assertEquals(enabled && mode.hasMaterial, materialOwnsInset)
                    assertEquals(insetPx.toFloat(), extraToolbarInset.value * (nativeHeightPx / 60f), .5f)
                }
                val viewport = compose.onNodeWithTag("native.queue.viewport").fetchSemanticsNode().boundsInRoot
                val toolbar = compose.onNodeWithTag("native.queue.toolbar").fetchSemanticsNode().boundsInRoot
                assertEquals("Toolbar height for $mode", nativeHeightPx + insetPx, toolbar.height, .5f)
                assertEquals("Inset reserved once for $mode", viewport.bottom, toolbar.bottom, .5f)
            }
        }
        QueueToolBarState.reset()
    }

    @Test fun `native toolbar applies no inner navigation inset and retains live palette backing`() =
        glassQueueLayerScenarios.`native toolbar applies no inner navigation inset and retains live palette backing`()

    @OptIn(ExperimentalFoundationApi::class)
    @Test fun `queue uses one capsule with a fixed final close action`() {
        val enabled = mutableStateOf(true)
        val clicks = IntArray(3)
        val controls = List(3) { index -> object : Icon {
            override val iconId = R.drawable.musical_notes
            override fun onShortClick() { clicks[index]++ }
            @Composable
            override fun ToolBarButton() {
                TabToolBar.Icon(
                    iconId = iconId, modifier = Modifier.testTag("queue_control_$index"),
                    onShortClick = this::onShortClick, onLongClick = {},
                )
            }
        } }
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
            )) {
                Row(Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically) {
                    // Represents the existing musical note and total: no Glass wrapper owns it.
                    Box(Modifier.size(32.dp).background(Color.Magenta).testTag("queue_native_total"))
                    GlassQueueToolbarActions(controls, controls.last(), GlassSettings(enabled = enabled.value))
                }
            }
        }
        val count = compose.onNodeWithTag("queue_native_total").fetchSemanticsNode().boundsInRoot
        val actions = compose.onNodeWithTag("queue.toolbar.actions").fetchSemanticsNode().boundsInRoot
        val arrow = compose.onNodeWithTag("queue_control_2").fetchSemanticsNode().boundsInRoot
        assertTrue(count.right <= actions.left)
        assertTrue(arrow.left >= actions.left && arrow.right <= actions.right)
        assertEquals(ToolbarAction.CLOSE_QUEUE, ToolbarSurface.QUEUE.resolveOrder("""["closeQueue","search"]""").last())
        assertTrue(ToolbarSurface.QUEUE.defaultVisible(ToolbarAction.CLOSE_QUEUE))
        val nativePixels = compose.onNodeWithTag("queue_native_total").captureToImage().toPixelMap()
        for (index in clicks.indices) compose.onNodeWithTag("queue_control_$index").performClick()
        compose.runOnIdle { enabled.value = false }
        for (index in clicks.indices) compose.onNodeWithTag("queue_control_$index").performClick()
        val offPixels = compose.onNodeWithTag("queue_native_total").captureToImage().toPixelMap()
        for (y in 0 until nativePixels.height) for (x in 0 until nativePixels.width)
            assertEquals(nativePixels[x, y], offPixels[x, y])
        compose.runOnIdle { for (count in clicks) assertEquals(2, count) }
    }

}
