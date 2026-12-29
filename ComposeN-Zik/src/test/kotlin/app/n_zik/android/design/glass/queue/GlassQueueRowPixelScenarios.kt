package app.n_zik.android.design.glass.queue

import androidx.compose.runtime.MutableState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.GlassTintSource
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.controls.explicitBadgeIconId
import app.n_zik.android.design.glass.controls.glassExplicitBadgeBackground
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography

internal class GlassQueueRowPixelScenarios(
    private val compose: ComposeContentTestRule,
) {

    fun `retained optical queue row follows draw only foreground changes without recomposition`() {
        val color = mutableStateOf(Color.Green)
        var compositions = 0
        val settings = GlassSettings(source = GlassTintSource.None, blur = 1f, depth = .05f,
            amount = .05f, film = 0f, rim = 0f,
            areaModes = mapOf(GlassArea.NowPlaying to GlassAreaMode.GlassOnly))
        compose.setContent {
            SideEffect { compositions++ }
            val shape = RoundedCornerShape(8.dp)
            val player = rememberCanvasBackdrop { drawRect(Color.Red) }
            CompositionLocalProvider(LocalAppearance provides Appearance(DefaultDarkColorPalette,
                Typography.fallback, shape, shape, shape), LocalGlassBackdrop provides player) {
                GlassQueuePanel(Modifier.size(180.dp, 80.dp), settings) {
                    val underlay = rememberQueueRowGlassBackdrop(Color.Transparent, settings)
                    CompositionLocalProvider(LocalQueueRowBackdrop provides underlay) {
                        GlassSongRowSurface(Color.Transparent, null, shape, settings, useNowPlayingMaterial = false,
                            paintBackground = false) { surface ->
                            Box(Modifier.size(180.dp, 80.dp).then(surface)) {
                                Box(Modifier.size(180.dp, 80.dp).graphicsLayer().drawBehind { drawRect(color.value) })
                            }
                        }
                        GlassSongRowSurface(Color.Transparent, Color.Transparent, shape, settings,
                            paintBackground = false) { surface ->
                            Box(Modifier.size(180.dp, 80.dp).graphicsLayer().testTag("draw.only.optics").then(surface))
                        }
                    }
                }
            }
        }
        fun pixels() = compose.onNodeWithTag("draw.only.optics").captureToImage().toPixelMap()
        assertPixel("first foreground recording reaches optics", Color.Green, pixels(), 80, 40)
        val settledCompositions = compositions
        compose.runOnIdle { color.value = Color.Cyan }
        compose.waitForIdle()
        assertEquals("the source changed only during draw", settledCompositions, compositions)
        assertPixel("draw only update reaches retained optics", Color.Cyan, pixels(), 80, 40)
    }

    fun `retained queue with two current occurrences keeps optics finite badge export and foreground sharp`() {
        val artwork = mutableStateOf(Color.Green)
        val elevated = mutableStateOf(-1)
        val probeIndex = mutableStateOf(0)
        val showProbe = mutableStateOf(false)
        val settings = GlassSettings(
            source = GlassTintSource.None, quality = GlassQuality.Balanced,
            film = 1f, rim = 0f, blur = 3f, vibrancy = 0f, depth = .3f, amount = .3f,
            areaModes = mapOf(
                GlassArea.NowPlaying to GlassAreaMode.GlassOnly,
                GlassArea.ActionButtons to GlassAreaMode.GlassOnly,
            ),
        )
        val highlight = Color.Blue.copy(alpha = .4f)
        val base = highlight.compositeOver(Color.Red)
        val badgeSettings = settings.copy(film = .25f)
        val badgeExpected = Color(0xFF4A4A4E).copy(alpha = badgeSettings.film)
            .compositeOver(highlight.compositeOver(base))
        var playerRecords = 0
        var scene: QueueRowScene? = null
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            val player = rememberLayerBackdrop(onDraw = { playerRecords++; drawContent() })
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
                ),
                LocalGlassBackdrop provides player,
                LocalGlassContainerBackdrop provides player,
            ) {
                Box(Modifier.size(180.dp, 240.dp)) {
                    Box(Modifier.size(180.dp, 140.dp).graphicsLayer().layerBackdrop(player).background(Color.Red))
                    GlassQueuePanel(Modifier.size(180.dp, 140.dp).testTag("retained.queue"), settings) {
                        val underlay = rememberQueueRowGlassBackdrop(Color.Transparent, settings)
                        val listState = rememberLazyListState()
                        val currentScene = LocalQueueRowScene.current
                        SideEffect { scene = currentScene }
                        CompositionLocalProvider(LocalQueueRowBackdrop provides underlay) {
                            // Overlap makes neighboring foreground observable at deterministic optical coordinates.
                            LazyColumn(
                                state = listState,
                                verticalArrangement = Arrangement.spacedBy((-40).dp),
                                modifier = Modifier.size(180.dp, 140.dp).graphicsLayer()
                                    .glassQueueListBackdrop(listState),
                            ) {
                                items(2, key = { "same-song-occurrence-$it" }, contentType = { "current-song" }) { index ->
                                    QueueGlassRowObjects(index, elevated.value == index) {
                                    GlassSongRowSurface(
                                        Color.Transparent, highlight, shape, settings, paintBackground = false,
                                        modifier = Modifier.zIndex(if (elevated.value == index) 1f else 0f),
                                    ) { surface ->
                                        Box(Modifier.size(180.dp, 80.dp)
                                            .testTag("retained.current.$index")
                                            .clip(shape).then(surface).clip(shape)) {
                                            if (index == 0) {
                                                Box(Modifier.offset(16.dp, 44.dp).size(48.dp, 32.dp)
                                                    .background(artwork.value))
                                            } else {
                                                Box(Modifier.offset(96.dp, 52.dp).size(16.dp)
                                                    .testTag("retained.sharp.glyph").drawBehind {
                                                        drawRect(Color.Yellow, size = Size(size.width / 2, size.height))
                                                    })
                                                Box(Modifier.offset(140.dp, 24.dp).size(20.dp)
                                                    .testTag("retained.explicit")
                                                    .glassExplicitBadgeBackground(badgeSettings)) {
                                                    Image(painterResource(explicitBadgeIconId(badgeSettings)), "Explicit")
                                                }
                                            }
                                        }
                                    }
                                    }
                                }
                            }
                        }
                    }
                    if (showProbe.value) Box(Modifier.offset(y = 160.dp).size(180.dp, 80.dp)
                        .testTag("retained.material.probe").drawBehind {
                            val material = scene?.rows?.firstOrNull { it.owner?.order == probeIndex.value }?.material
                            if (material != null) with(material) {
                                drawBackdrop(this@drawBehind, layerCoordinates, null)
                            }
                        })
                }
            }
        }
        fun row() = compose.onNodeWithTag("retained.current.1").captureToImage().toPixelMap()
        compose.waitForIdle()
        compose.onNodeWithTag("retained.queue").captureToImage()
        var image = row()
        compose.runOnIdle {
            val captures = requireNotNull(scene).rows
            assertEquals("both occurrences of one song retain a separate foreground", 2, captures.size)
            assertTrue("row identity must not be the song id", captures[0].key !== captures[1].key)
            assertTrue("both foreground recordings are ready: " + captures.map {
                "bounds=${it.bounds}, recorded=${it.foreground.hasRecording}, attached=${it.foreground.layerCoordinates?.isAttached}"
            }, captures.all { it.foreground.hasRecording })
        }
        assertPixel("neighbor foreground passes through nonzero optics", highlight.compositeOver(Color.Green), image, 40, 20)
        assertPixel("overlapping current row includes the material of the occurrence behind it",
            highlight.compositeOver(base), image, 100, 20)
        assertPixel("the nonoverlapping row material contains its player", base, image, 80, 64)
        val badge = compose.onNodeWithTag("retained.explicit").captureToImage().toPixelMap()
        val badgeGap = badge[badge.width / 2, badge.height * 2 / 5]
        assertEquals("badge film composites over its row export red", badgeExpected.red, badgeGap.red, .025f)
        assertEquals("badge film composites over its row export green", badgeExpected.green, badgeGap.green, .025f)
        assertEquals("badge film composites over its row export blue", badgeExpected.blue, badgeGap.blue, .025f)
        val glyph = compose.onNodeWithTag("retained.sharp.glyph").captureToImage().toPixelMap()
        assertEquals("foreground glyph remains sharp", Color.Yellow, glyph[glyph.width / 4, glyph.height / 2])
        assertEquals("optics do not smear the glyph into its right half", base.red,
            glyph[glyph.width * 3 / 4, glyph.height / 2].red, .025f)

        compose.runOnIdle { artwork.value = Color.Cyan }
        compose.waitForIdle()
        image = row()
        assertPixel("retained neighbor artwork change reaches current row", highlight.compositeOver(Color.Cyan), image, 40, 20)
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        row()
        val settledRecords = playerRecords
        assertTrue("the retained player was actually recorded", settledRecords > 0)
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            image = row()
            assertPixel("two current materials settle without recursive feedback", base, image, 80, 64)
        }
        assertEquals("idle materials do not continually re-record their retained player", settledRecords, playerRecords)

        assertReversalExports(showProbe, probeIndex, elevated, highlight, base)
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        row()
        fun materialVersions() = requireNotNull(scene).rows.map { it.material?.contentVersion }
        val settledMaterials = compose.runOnIdle { materialVersions() }
        val settledPlayerAfterReversal = playerRecords
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            row()
        }
        assertEquals("reversed material exports stop recording at idle", settledMaterials,
            compose.runOnIdle { materialVersions() })
        assertEquals("reversal does not restart the player recording loop", settledPlayerAfterReversal, playerRecords)
    }

    private fun assertReversalExports(
        showProbe: MutableState<Boolean>,
        probeIndex: MutableState<Int>,
        elevated: MutableState<Int>,
        highlight: Color,
        base: Color,
    ) {
        repeat(4) { iteration ->
            compose.runOnIdle {
                showProbe.value = false
                elevated.value = if (iteration % 2 == 0) 0 else 1
            }
            compose.waitForIdle()
            val front = if (iteration % 2 == 0) 0 else 1
            val behind = 1 - front
            fun overlap(index: Int) = compose.onNodeWithTag("retained.current.$index")
                .captureToImage().toPixelMap()
            val visibleFront = overlap(front)
            assertPixel("drag reversal $iteration is correct before any diagnostic probe exists",
                highlight.compositeOver(base), visibleFront, 100, if (front == 0) 60 else 20)
            compose.runOnIdle { showProbe.value = true; probeIndex.value = behind }
            val behindExport = compose.onNodeWithTag("retained.material.probe").captureToImage().toPixelMap()
            assertPixel("drag reversal $iteration lower export excludes the front row",
                base, behindExport, 100, if (behind == 0) 60 else 20)
            compose.runOnIdle { probeIndex.value = front }
            val frontExport = compose.onNodeWithTag("retained.material.probe").captureToImage().toPixelMap()
            assertPixel("drag reversal $iteration front export includes the lower material once",
                highlight.compositeOver(base), frontExport, 100, if (front == 0) 60 else 20)
            assertPixel("drag reversal $iteration includes the lower material exactly once",
                highlight.compositeOver(base), overlap(front), 100, if (front == 0) 60 else 20)
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            assertPixel("drag reversal $iteration settles without a feedback cycle",
                highlight.compositeOver(base), overlap(front), 100, if (front == 0) 60 else 20)
        }
    }

    fun `selected glass follows objects behind it without echoing its own moving foreground`() {
        val showNeighbor = mutableStateOf(false)
        val neighborX = mutableStateOf(8.dp)
        val neighborColor = mutableStateOf(Color.Green)
        val selectedY = mutableStateOf(8.dp)
        val playerColor = mutableStateOf(Color.Red)
        val nativeFill = mutableStateOf(Color.Blue.copy(alpha = .35f))
        val ownMarker = Color.Yellow.copy(alpha = .5f)
        val settings = GlassSettings(
            source = GlassTintSource.None, quality = GlassQuality.Balanced,
            film = 0f, rim = 0f, blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f,
            areaModes = mapOf(GlassArea.NowPlaying to GlassAreaMode.GlassOnly),
        )
        compose.setContent {
            val shape = RoundedCornerShape(0.dp)
            val player = rememberCanvasBackdrop {
                drawRect(playerColor.value)
                drawRect(Color.White, Offset(size.width * .75f, 0f), Size(size.width * .25f, size.height))
            }
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
                ),
                LocalGlassBackdrop provides player,
                LocalGlassContainerBackdrop provides player,
            ) {
                GlassQueuePanel(Modifier.size(180.dp, 140.dp).drawBehind {
                    drawRect(playerColor.value)
                    drawRect(Color.White, Offset(size.width * .75f, 0f), Size(size.width * .25f, size.height))
                }.background(nativeFill.value), settings) {
                    val underlay = rememberQueueRowGlassBackdrop(nativeFill.value, settings)
                    CompositionLocalProvider(LocalQueueRowBackdrop provides underlay) {
                        if (showNeighbor.value) {
                            QueueGlassRowObjects(0) {
                            GlassSongRowSurface(
                                Color.Transparent, null, shape, settings,
                                useNowPlayingMaterial = false, paintBackground = false,
                            ) { surface ->
                                Box(Modifier.offset(neighborX.value, 24.dp).size(120.dp, 80.dp).then(surface)) {
                                    Box(Modifier.offset(16.dp, 16.dp).size(16.dp).background(neighborColor.value))
                                }
                            }
                            }
                        }
                        QueueGlassRowObjects(1) {
                        GlassSongRowSurface(
                            Color.Transparent, Color.Transparent, shape, settings, paintBackground = false,
                        ) { surface ->
                            Box(Modifier.offset(y = selectedY.value).size(180.dp, 80.dp)
                                .testTag("selected.scene.row").then(surface)) {
                                Box(Modifier.offset(96.dp, 56.dp).size(16.dp).background(ownMarker))
                            }
                        }
                        }
                    }
                }
            }
        }

        fun base() = nativeFill.value.compositeOver(playerColor.value)
        fun pixels(): PixelMap {
            compose.waitForIdle()
            return compose.onNodeWithTag("selected.scene.row").captureToImage().toPixelMap()
        }
        fun assertUnderlay(image: PixelMap) {
            assertPixel("queue alpha over player", base(), image, 64, 16)
            assertPixel("player pattern through queue alpha", nativeFill.value.compositeOver(Color.White), image, 160, 16)
            assertPixel("own marker is drawn exactly once above the material",
                ownMarker.compositeOver(base()), image, 104, 64)
        }

        var image = pixels()
        assertUnderlay(image)
        assertPixel("no neighbor before composition", base(), image, 32, 40)

        compose.runOnIdle { showNeighbor.value = true }
        compose.waitForIdle()
        image = pixels()
        assertPixel("late first neighbor recording reaches selected material", Color.Green, image, 32, 40)
        assertUnderlay(image)

        compose.runOnIdle { neighborColor.value = Color.Cyan }
        compose.waitForIdle()
        assertPixel("mounted neighbor artwork update", Color.Cyan, pixels(), 32, 40)

        compose.runOnIdle { neighborX.value = 56.dp }
        compose.waitForIdle()
        image = pixels()
        assertPixel("neighbor leaves no stale artwork", base(), image, 32, 40)
        assertPixel("neighbor follows its window coordinates", Color.Cyan, image, 80, 40)

        compose.runOnIdle { selectedY.value = 24.dp }
        compose.waitForIdle()
        image = pixels()
        assertPixel("moving selected pane samples the neighbor at its new local position", Color.Cyan, image, 80, 24)
        assertPixel("selected foreground leaves no self echo at its former window position", base(), image, 104, 48)
        assertUnderlay(image)

        compose.runOnIdle { showNeighbor.value = false }
        compose.waitForIdle()
        image = pixels()
        assertPixel("disposed neighbor is absent from retained source", base(), image, 80, 24)
        assertUnderlay(image)

        compose.runOnIdle { playerColor.value = Color.Magenta }
        compose.waitForIdle()
        assertUnderlay(pixels())

        compose.runOnIdle { nativeFill.value = Color.Blue.copy(alpha = .6f) }
        compose.waitForIdle()
        assertUnderlay(pixels())
    }

    fun `queue role film retains native highlight alpha and scene objects at full film then settles idle`() {
        val film = mutableStateOf(0f)
        val tintSource = mutableStateOf(GlassTintSource.None)
        var playerSamples = 0
        val player = object : Backdrop {
            override val isCoordinatesDependent = false
            override val contentVersion = 0

            override fun DrawScope.drawBackdrop(
                density: Density,
                coordinates: LayoutCoordinates?,
                layerBlock: (GraphicsLayerScope.() -> Unit)?,
            ) {
                playerSamples++
                drawRect(Color.Red)
                drawRect(Color.White, Offset(size.width * .75f, 0f), Size(size.width * .25f, size.height))
            }
        }
        compose.setContent {
            val shape = RoundedCornerShape(0.dp)
            val settings = GlassSettings(
                source = tintSource.value, customColor = Color.Blue.toArgb(), tintStrength = 1f,
                quality = GlassQuality.Balanced, film = film.value, rim = 0f,
                blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f,
                areaModes = mapOf(GlassArea.NowPlaying to GlassAreaMode.GlassOnly),
            )
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
                ),
                LocalGlassBackdrop provides player,
                LocalGlassContainerBackdrop provides player,
            ) {
                GlassQueuePanel(Modifier.size(180.dp, 80.dp).drawBehind {
                    drawRect(Color.Red)
                    drawRect(Color.White, Offset(size.width * .75f, 0f), Size(size.width * .25f, size.height))
                }, settings) {
                    val underlay = rememberQueueRowGlassBackdrop(Color.Transparent, settings)
                    CompositionLocalProvider(LocalQueueRowBackdrop provides underlay) {
                        GlassSongRowSurface(
                            Color.Transparent, null, shape, settings,
                            useNowPlayingMaterial = false, paintBackground = false,
                        ) { surface ->
                            Box(Modifier.size(180.dp, 80.dp).then(surface)) {
                                Box(Modifier.offset(16.dp, 16.dp).size(16.dp).background(Color.Green))
                            }
                        }
                        GlassSongRowSurface(
                            Color.Transparent, Color.Magenta.copy(alpha = .4f), shape, settings,
                            paintBackground = false,
                        ) { surface ->
                            Box(Modifier.size(180.dp, 80.dp).testTag("selected.scene.film").then(surface))
                        }
                    }
                }
            }
        }
        fun pixels(): PixelMap {
            compose.waitForIdle()
            return compose.onNodeWithTag("selected.scene.film").captureToImage().toPixelMap()
        }
        for (source in listOf(GlassTintSource.None, GlassTintSource.Custom)) {
            for (opacity in listOf(0f, .5f, 1f)) {
                compose.runOnIdle { tintSource.value = source; film.value = opacity }
                compose.waitForIdle()
                val image = pixels()
                val tint = (if (source == GlassTintSource.None) Color.Magenta else Color.Blue)
                    .copy(alpha = .4f * opacity)
                assertPixel("$source film=$opacity preserves player", tint.compositeOver(Color.Red), image, 80, 40)
                assertPixel("$source film=$opacity preserves player pattern", tint.compositeOver(Color.White), image, 160, 40)
                assertPixel("$source film=$opacity preserves neighbor object", tint.compositeOver(Color.Green), image, 24, 24)
            }
        }

        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        pixels()
        val settledSamples = playerSamples
        assertTrue("the real selected material must have sampled its player source", settledSamples > 0)
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            val image = pixels()
            assertPixel("settled full film retains the neighbor", Color.Blue.copy(alpha = .4f).compositeOver(Color.Green), image, 24, 24)
        }
        assertEquals("an idle queue must reuse its settled optical capture", settledSamples, playerSamples)
    }

    fun assertPixel(
        message: String, expected: Color, image: PixelMap, x: Int, y: Int, logicalHeight: Int = 80,
    ) {
        val actual = image[x * image.width / 180, y * image.height / logicalHeight]
        assertEquals("$message red", expected.red, actual.red, .015f)
        assertEquals("$message green", expected.green, actual.green, .015f)
        assertEquals("$message blue", expected.blue, actual.blue, .015f)
        assertEquals("$message alpha", expected.alpha, actual.alpha, .015f)
    }
}
