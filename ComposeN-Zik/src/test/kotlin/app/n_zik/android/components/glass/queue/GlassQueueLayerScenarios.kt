package app.n_zik.android.components.glass.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassContextArea
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.GlassTintSource
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.controls.glassChipBackground
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.material.glassSwipeActionBackground
import app.n_zik.android.components.player.queue.rememberPlayerQueueBackdrop
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography

internal class GlassQueueLayerScenarios(
    private val compose: ComposeContentTestRule,
) {
    fun `queue player source retains real player objects beneath the live native scrim`() {
        val expansion = mutableStateOf(0f)
        var compositions = 0
        compose.setContent {
            androidx.compose.runtime.SideEffect { compositions++ }
            val player = rememberCanvasBackdrop {
                drawRect(Color.Red)
                drawRect(Color.White, androidx.compose.ui.geometry.Offset(size.width / 2f, 0f),
                    androidx.compose.ui.geometry.Size(size.width / 2f, size.height))
            }
            val source = rememberPlayerQueueBackdrop(player) { expansion.value }
            Box(Modifier.size(64.dp).testTag("queue.player.scrim").drawBehind {
                with(source) { drawBackdrop(this@drawBehind, null, null) }
            })
        }
        compose.waitForIdle()
        val settled = compositions
        for (fraction in listOf(0f, .325f, .65f, 1f)) {
            compose.runOnIdle { expansion.value = fraction }
            val pixels = compose.onNodeWithTag("queue.player.scrim").captureToImage().toPixelMap()
            val scrim = Color.Black.copy(alpha = (fraction / .65f).coerceIn(0f, 1f) * .5f)
            assertColorClose(scrim.compositeOver(Color.Red), pixels[16, 32])
            assertColorClose(scrim.compositeOver(Color.White), pixels[48, 32])
        }
        assertEquals("scrim animation is observed during draw", settled, compositions)
    }

    fun `queue mini and row sources retain the native panel beneath the translucent list`() {
        val panelFill = mutableStateOf(Color.Blue.copy(alpha = .5f))
        val listFill = Color.Green.copy(alpha = .25f)
        var list: LayerBackdrop? = null
        var miniSource: Backdrop? = null
        var rowSource: Backdrop? = null
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            val settings = GlassSettings(enabled = true)
            val player = rememberCanvasBackdrop { drawRect(Color.Red) }
            CompositionLocalProvider(LocalAppearance provides Appearance(DefaultDarkColorPalette,
                Typography.fallback, shape, shape, shape), LocalGlassBackdrop provides player) {
                Column {
                    GlassQueuePanel(Modifier.size(64.dp).glassQueuePanelBackground(panelFill.value, shape, settings), settings,
                        panelBackgroundColor = panelFill.value, panelShape = shape) {
                        val currentList = LocalQueueListBackdrop.current
                        val currentRowSource = rememberQueueRowGlassBackdrop(listFill, settings)
                        androidx.compose.runtime.SideEffect { list = currentList; rowSource = currentRowSource }
                        Box(Modifier.size(64.dp).glassQueueListBackdrop(rememberLazyListState())
                            .glassQueueListBackground(listFill, settings))
                        QueueEmbeddedMini {
                            val source = LocalGlassContainerBackdrop.current
                            androidx.compose.runtime.SideEffect { miniSource = source }
                        }
                    }
                    Box(Modifier.size(64.dp).testTag("panel.mini.source").drawBehind {
                        miniSource?.let { with(it) { drawBackdrop(this@drawBehind, list?.layerCoordinates, null) } }
                    })
                    Box(Modifier.size(64.dp).testTag("panel.row.source").drawBehind {
                        rowSource?.let { with(it) { drawBackdrop(this@drawBehind, list?.layerCoordinates, null) } }
                    })
                }
            }
        }
        for (alpha in listOf(.5f, 1f, 0f)) {
            compose.runOnIdle { panelFill.value = Color.Blue.copy(alpha = alpha) }
            val expected = listFill.compositeOver(panelFill.value.compositeOver(Color.Red))
            for (tag in listOf("panel.mini.source", "panel.row.source")) {
                val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
                assertColorClose(expected, pixels[pixels.width / 2, pixels.height / 2])
            }
        }
    }

    fun setAppearanceContent(content: @Composable () -> Unit) {
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
            )) { content() }
        }
    }

    fun `only current queue row and revealed swipe use Glass over the native queue fill`() {
        val enabled = mutableStateOf(false)
        val currentId = mutableStateOf("first")
        val revealed = mutableStateOf(true)
        val nativeFill = Color.Green.copy(alpha = .5f)
        var isolatedSource: Backdrop? = null
        var listCoordinates: androidx.compose.ui.layout.LayoutCoordinates? = null
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            val settings = GlassSettings(enabled = enabled.value, source = GlassTintSource.Custom,
                customColor = 0xFFFFFF00.toInt(), film = 1f, rim = 1f)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
            ), LocalGlassBackdrop provides rememberCanvasBackdrop { drawRect(Color.Blue) }) {
                Column {
                    GlassQueuePanel(settings = settings) {
                        val safeSource = rememberQueueRowGlassBackdrop(nativeFill, settings)
                        isolatedSource = safeSource
                        NativeQueueRows(settings) {
                            CompositionLocalProvider(LocalQueueRowBackdrop provides safeSource) {
                                Column(Modifier.background(Color.Blue).then(Modifier.onGloballyPositioned { listCoordinates = it })) {
                                    for (id in listOf("first", "second")) {
                                        val row = if (id == currentId.value)
                                            Modifier.glassNowPlayingRow(Color.Transparent, Color.Red.copy(alpha = .25f), shape, settings)
                                        else Modifier.background(Color.Transparent)
                                        Box(Modifier.size(64.dp, 24.dp).testTag(id).then(row))
                                    }
                                    Box(Modifier.size(64.dp, 24.dp).testTag("swipe_queue")
                                        .glassSwipeActionBackground(Color.Red, shape, revealed.value, settings,
                                            backdropColor = Color.Blue))
                                    Box(Modifier.size(64.dp, 24.dp).testTag("native_chip")
                                        .glassChipBackground(Color.Red, shape, settings))
                                }
                            }
                        }
                    }
                    Box(Modifier.size(64.dp).testTag("isolated_queue_source").drawBehind {
                        isolatedSource?.let { source -> with(source) {
                            drawBackdrop(this@drawBehind, listCoordinates, null)
                        } }
                    })
                }
            }
        }
        fun pixel(tag: String): Color {
            val image = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
            return image[image.width / 2, image.height / 2]
        }
        val nativeCurrent = pixel("first")
        val nativeOther = pixel("second")
        val nativeSwipe = pixel("swipe_queue")
        assertColorClose(nativeFill.compositeOver(Color.Blue), pixel("isolated_queue_source"))
        compose.runOnIdle { enabled.value = true }
        assertNotEquals(nativeCurrent, pixel("first"))
        assertEquals(nativeOther, pixel("second"))
        assertNotEquals(nativeSwipe, pixel("swipe_queue"))
        assertColorClose(Color.Red, pixel("native_chip"))
        compose.runOnIdle { currentId.value = "second"; revealed.value = false }
        assertEquals(nativeOther, pixel("first"))
        assertNotEquals(nativeCurrent, pixel("second"))
        assertEquals(nativeSwipe, pixel("swipe_queue"))
        compose.runOnIdle { enabled.value = false }
        assertEquals(nativeCurrent, pixel("second"))
    }

    fun `queue mini remains painted above the fixed toolbar with Glass on and off`() {
        val enabled = mutableStateOf(true)
        var embedded = false
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
            )) {
                GlassQueuePanel(
                    modifier = Modifier.size(120.dp).background(Color.Blue).testTag("queue_overflow"),
                    settings = GlassSettings(enabled = enabled.value),
                ) {
                    GlassQueueToolbar(
                        modifier = Modifier.fillMaxWidth().height(40.dp).align(Alignment.BottomCenter),
                        settings = GlassSettings(enabled = enabled.value),
                    ) {
                        QueueEmbeddedMini {
                            embedded = LocalEmbeddedQueueMini.current
                            Box(Modifier.fillMaxWidth().height(24.dp).offset(y = (-32).dp)
                                .background(Color.Red))
                        }
                    }
                }
            }
        }
        fun assertMiniPainted() {
            val panel = compose.onNodeWithTag("queue_overflow").captureToImage().toPixelMap()
            // The mini occupies y=48..72dp above the toolbar at y=80dp.
            assertColorClose(Color.Red, panel[panel.width / 2, panel.height / 2])
            compose.runOnIdle { assertTrue(embedded) }
        }
        assertMiniPainted()
        compose.runOnIdle { enabled.value = false }
        assertMiniPainted()
    }

    fun `queue backgrounds preserve exact native fills across Glass film and live palettes`() {
        val enabled = mutableStateOf(false)
        val film = mutableStateOf(0f)
        val fill = mutableStateOf(Color.Transparent)
        val palettes = listOf(
            DefaultDarkColorPalette.copy(background0 = Color(0xFF184838), background2 = Color(0xFF684028)),
            DefaultDarkColorPalette.copy(background0 = Color(0xFFE0D8F0), background2 = Color(0xFFB8D8E8), isDark = false),
        )
        val palette = mutableStateOf(palettes.first())
        compose.setContent {
            val shape = RoundedCornerShape(0.dp)
            val settings = GlassSettings(enabled = enabled.value, quality = GlassQuality.Performance,
                film = film.value, rim = 1f, source = GlassTintSource.Custom,
                customColor = 0xFFFF00FF.toInt(), tintStrength = 1f)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                palette.value, Typography.fallback, shape, shape, shape,
            )) {
                Column(Modifier.background(Color.Blue).testTag("native.backgrounds")) {
                    Box(Modifier.size(64.dp).glassQueuePanelBackground(fill.value, shape, settings))
                    Box(Modifier.size(64.dp).glassQueueListBackground(fill.value, settings))
                    Box(Modifier.size(64.dp).background(queueContentBackground(fill.value, settings)))
                }
            }
        }
        for (theme in palettes) {
            compose.runOnIdle { palette.value = theme }
            for (nativeFill in listOf(Color.Transparent, theme.background2.copy(alpha = .5f), theme.background2)) {
                for (glassEnabled in listOf(false, true)) for (opacity in listOf(0f, .5f, 1f)) {
                    compose.runOnIdle { fill.value = nativeFill; enabled.value = glassEnabled; film.value = opacity }
                    val image = compose.onNodeWithTag("native.backgrounds").captureToImage().toPixelMap()
                    val expected = nativeFill.compositeOver(Color.Blue)
                    for (index in 0..2) {
                        assertColorClose(expected, image[image.width / 2, image.height * (index * 2 + 1) / 6])
                    }
                    assertEquals(nativeFill, queueContentBackground(nativeFill,
                        GlassSettings(enabled = glassEnabled, film = opacity)))
                }
            }
        }
    }

    fun `Modern transparency and Essential opaque native fills survive Glass over contrasting underlays`() {
        val enabled = mutableStateOf(false)
        val film = mutableStateOf(0f)
        val underlay = mutableStateOf(Color.Blue)
        val modern = mutableStateOf(true)
        val nativeList = Color(0xFF80B050)
        compose.setContent {
            val shape = RoundedCornerShape(0.dp)
            val settings = GlassSettings(enabled = enabled.value, quality = GlassQuality.Balanced,
                film = film.value, rim = 1f, source = GlassTintSource.Custom,
                customColor = 0xFFFF00FF.toInt(), tintStrength = 1f,
                blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f)
            val backdrop = rememberCanvasBackdrop { drawRect(underlay.value) }
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette,
                    Typography.fallback, shape, shape, shape),
                LocalGlassBackdrop provides backdrop,
            ) {
                Box(Modifier.background(underlay.value)) {
                    GlassQueuePanel(Modifier.size(64.dp, 128.dp).testTag("modern.queue")
                        .glassQueuePanelBackground(if (modern.value) Color.Transparent
                            else DefaultDarkColorPalette.background2, shape, settings), settings) {
                        Box(Modifier.size(64.dp).align(Alignment.BottomCenter)
                            .glassQueueListBackground(nativeList.copy(alpha = if (modern.value) .5f else 1f), settings))
                    }
                }
            }
        }
        for (isModern in listOf(true, false)) for (background in listOf(Color.Blue, Color.Red)) {
            compose.runOnIdle { enabled.value = false; underlay.value = background; modern.value = isModern }
            val off = compose.onNodeWithTag("modern.queue").captureToImage().toPixelMap()
            val x = off.width / 2
            assertColorClose(if (isModern) background else DefaultDarkColorPalette.background2,
                off[x, off.height / 4])
            val expectedList = if (isModern) nativeList.copy(alpha = .5f).compositeOver(background) else nativeList
            assertColorClose(expectedList, off[x, off.height * 3 / 4])
            for (opacity in listOf(0f, .5f, 1f)) {
                compose.runOnIdle { enabled.value = true; film.value = opacity }
                val on = compose.onNodeWithTag("modern.queue").captureToImage().toPixelMap()
                // Compare interiors only: Glass may add the requested outer contour.
                for (y in off.height / 8 until off.height * 7 / 8)
                    assertEquals("Native fill modern=$isModern film=$opacity y=$y", off[x, y], on[x, y])
            }
            compose.runOnIdle { enabled.value = false }
            val restored = compose.onNodeWithTag("modern.queue").captureToImage().toPixelMap()
            for (y in 0 until off.height) for (pixelX in 0 until off.width) {
                assertEquals("Restored modern=$isModern at $pixelX,$y", off[pixelX, y], restored[pixelX, y])
            }
        }
    }

    fun `hosted and standalone queue preserve the same single native fill in every Menus mode`() {
        val mode = mutableStateOf(GlassAreaMode.GlassOnly)
        val enabled = mutableStateOf(true)
        val film = mutableStateOf(.5f)
        val fill = mutableStateOf(Color.Red)
        setAppearanceContent {
            val settings = GlassSettings(enabled = enabled.value, quality = GlassQuality.Performance,
                film = film.value, rim = 1f,
                areaModes = mapOf(GlassArea.Menus to GlassAreaMode.Disabled),
                contextModes = mapOf(GlassContextArea(GlassScope.Queue, GlassArea.Menus) to mode.value))
            val shape = RoundedCornerShape(0.dp)
            Column(Modifier.background(Color.Blue)) {
                // A Modern host is transparent; its list owns the one native fill.
                GlassQueuePanel(Modifier.size(64.dp).testTag("hosted.native")
                    .glassQueuePanelBackground(Color.Transparent, shape, settings), settings) {
                    Box(Modifier.size(64.dp).glassQueueListBackground(fill.value, settings))
                }
                Box(Modifier.size(64.dp).testTag("standalone.native")
                    .glassQueueListBackground(fill.value, settings))
            }
        }
        for (nativeFill in listOf(Color.Red, Color.Red.copy(alpha = .5f), Color.Transparent)) {
            for (glassEnabled in listOf(false, true)) for (value in GlassAreaMode.entries) {
                for (opacity in listOf(0f, .5f, 1f)) {
                    compose.runOnIdle {
                        fill.value = nativeFill; enabled.value = glassEnabled; mode.value = value; film.value = opacity
                    }
                    val expected = nativeFill.compositeOver(Color.Blue)
                    val hosted = compose.onNodeWithTag("hosted.native").captureToImage().toPixelMap()
                    val standalone = compose.onNodeWithTag("standalone.native").captureToImage().toPixelMap()
                    assertColorClose(expected, hosted[hosted.width / 2, hosted.height / 2])
                    assertColorClose(expected, standalone[standalone.width / 2, standalone.height / 2])
                    assertEquals(hosted.width, standalone.width)
                    assertEquals(hosted.height, standalone.height)
                    for (y in 0 until hosted.height) for (x in 0 until hosted.width) {
                        assertEquals("Single contour $value fill=$nativeFill at $x,$y", hosted[x, y], standalone[x, y])
                    }
                }
            }
        }
    }

    fun `mini receives the list recording without the overlay and escapes native row policy`() {
        var recorded: LayerBackdrop? = null
        var sampled: Backdrop? = null
        var miniSource: Any? = null
        var embedded = false
        var nativeRows = true
        compose.setContent {
            Column {
                val safeUnderlay = rememberCanvasBackdrop { drawRect(Color.Blue) }
                CompositionLocalProvider(LocalGlassBackdrop provides safeUnderlay) {
                    GlassQueuePanel(settings = GlassSettings(enabled = true)) {
                        val source = LocalQueueListBackdrop.current
                        recorded = source
                        sampled = LocalQueueGlassBackdrop.current
                        Box(Modifier.size(64.dp).glassQueueListBackdrop(rememberLazyListState())
                            .background(Color.Green.copy(alpha = .5f)))
                        // This sibling represents the mini/toolbar: it must not enter the list recording.
                        Box(Modifier.size(64.dp).background(Color.Magenta))
                        NativeQueueRows(GlassSettings(enabled = true)) {
                            QueueEmbeddedMini {
                                miniSource = LocalGlassContainerBackdrop.current
                                embedded = LocalEmbeddedQueueMini.current
                                nativeRows = LocalNativeQueueRows.current
                            }
                        }
                    }
                }
                val source = sampled
                Box(Modifier.size(64.dp).testTag("list_sample").drawBehind {
                    if (source != null) with(source) {
                        drawBackdrop(this@drawBehind, recorded?.layerCoordinates, null)
                    }
                })
            }
        }
        val sample = compose.onNodeWithTag("list_sample").captureToImage().toPixelMap()
        assertColorClose(Color.Green.copy(alpha = .5f).compositeOver(Color.Blue), sample[sample.width / 2, sample.height / 2])
        compose.runOnIdle {
            assertTrue(sampled === miniSource)
            assertTrue(embedded)
            assertFalse(nativeRows)
        }
    }

    fun `queue sampling stays live while the list is scrolling`() {
        val rowColor = mutableStateOf(Color.Green)
        var recorded: LayerBackdrop? = null
        lateinit var listState: LazyListState
        lateinit var scope: CoroutineScope
        var scrolling: Job? = null
        compose.setContent {
            listState = rememberLazyListState()
            scope = rememberCoroutineScope()
            Column {
                GlassQueuePanel(settings = GlassSettings(enabled = true)) {
                    recorded = LocalQueueListBackdrop.current
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.size(64.dp).glassQueueListBackdrop(listState).background(rowColor.value),
                    ) {
                        items(4) { Box(Modifier.size(64.dp)) }
                    }
                }
                Box(Modifier.size(64.dp).testTag("scrolling_list_sample").drawBehind {
                    recorded?.let { source ->
                        with(source) { drawBackdrop(this@drawBehind, source.layerCoordinates, null) }
                    }
                })
            }
        }
        fun assertSample(expected: Color) {
            val pixels = compose.onNodeWithTag("scrolling_list_sample").captureToImage().toPixelMap()
            assertColorClose(expected, pixels[pixels.width / 2, pixels.height / 2])
        }
        assertSample(Color.Green)
        compose.runOnIdle { scrolling = scope.launch { listState.scroll { awaitCancellation() } } }
        compose.runOnIdle {
            assertTrue(listState.isScrollInProgress)
            rowColor.value = Color.Red
        }
        assertSample(Color.Red)
        compose.runOnIdle {
            assertTrue(listState.isScrollInProgress)
            scrolling?.cancel()
        }
    }

    fun `native toolbar applies no inner navigation inset and retains live palette backing`() {
        val palette = mutableStateOf(DefaultDarkColorPalette)
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            val settings = GlassSettings(film = 1f, rim = 1f,
                areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.Disabled))
            CompositionLocalProvider(LocalAppearance provides Appearance(
                palette.value, Typography.fallback, shape, shape, shape,
            )) {
                GlassQueuePanel(Modifier.size(120.dp).background(Color.Blue), settings) {
                    GlassQueueToolbar(Modifier.fillMaxWidth().height(64.dp).align(Alignment.BottomCenter)
                        .testTag("inset_toolbar"), settings, systemBottomInset = 24.dp) {
                        Box(Modifier.fillMaxWidth().height(16.dp).align(Alignment.BottomEnd)
                            .background(Color.Red))
                        QueueEmbeddedMini {
                            Box(Modifier.fillMaxWidth().height(16.dp).offset(y = (-20).dp).background(Color.Green))
                        }
                    }
                }
            }
        }
        val pixels = compose.onNodeWithTag("inset_toolbar").captureToImage().toPixelMap()
        assertColorClose(DefaultDarkColorPalette.background1, pixels[pixels.width / 2, pixels.height / 2])
        assertColorClose(Color.Red, pixels[pixels.width / 2, pixels.height - 1])
        val updated = DefaultDarkColorPalette.copy(background1 = Color(0xFFB8D8E8), isDark = false)
        compose.runOnIdle { palette.value = updated }
        val themed = compose.onNodeWithTag("inset_toolbar").captureToImage().toPixelMap()
        assertColorClose(updated.background1, themed[themed.width / 2, themed.height / 2])
        assertColorClose(Color.Red, themed[themed.width / 2, themed.height - 1])
    }

    fun assertColorClose(expected: Color, actual: Color) {
        assertEquals(expected.red, actual.red, .01f)
        assertEquals(expected.green, actual.green, .01f)
        assertEquals(expected.blue, actual.blue, .01f)
        assertEquals(expected.alpha, actual.alpha, .01f)
    }
}
