package app.n_zik.android.app.navigation.nav

import android.app.Application
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.ModernBlackColorPalette
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.R
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.GlassTintSource
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.material.glassMaterial
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
// API 32 exercises real blur without Robolectric's unsupported API 33 lens shader.
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassNavigationBackgroundTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `containerless player selector allocates two full action cells`() {
        val glass = mutableStateOf(false)
        compose.setContent {
            val shape = RoundedCornerShape(12.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                ModernBlackColorPalette, Typography.fallback, shape, shape, shape,
            )) {
                GlassNavigationTabs(0, listOf(0, 1), {}, GlassSettings(enabled = glass.value), false,
                    modifier = Modifier.size(96.dp, 48.dp), drawContainer = false, contentInset = 0.dp,
                ) {
                    Box(Modifier.fillMaxSize().testTag("audio-cell"))
                    Box(Modifier.fillMaxSize().testTag("video-cell"))
                }
            }
        }
        for (enabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = enabled }
            for (tag in listOf("audio-cell", "video-cell")) {
                compose.onNodeWithTag(tag, useUnmergedTree = true).assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
            }
        }
    }

    @Test fun `player selector overlay draws outside the clipped toolbar only during motion`() {
        val overlay = GlassTabIndicatorOverlay()
        val active = mutableStateOf(false)
        compose.setContent {
            Box(Modifier.size(120.dp).drawGlassTabIndicatorOverlay(overlay)
                .background(Color.Black).testTag("overlay-host"),
            ) {
                Box(Modifier.offset(36.dp, 36.dp).size(48.dp).clipToBounds()) {
                    Box(Modifier.fillMaxSize().glassTabIndicatorOverflow(overlay) { active.value }
                        .drawBehind {
                            val outward = 12.dp.toPx()
                            drawRect(Color.Red, Offset(-outward, -outward), Size(size.width + 2 * outward, size.height + 2 * outward))
                        },
                    )
                }
            }
        }
        val outside = with(compose.density) { 30.dp.roundToPx() }
        val inside = with(compose.density) { 60.dp.roundToPx() }
        fun assertPixels(outsideColor: Color) {
            val pixels = compose.onNodeWithTag("overlay-host").captureToImage().toPixelMap()
            assertEquals(outsideColor, pixels[outside, inside])
            assertEquals(Color.Red, pixels[inside, inside])
        }
        assertPixels(Color.Black)
        compose.runOnIdle { active.value = true }
        assertPixels(Color.Red)
        compose.runOnIdle { active.value = false }
        assertPixels(Color.Black)
    }

    @Test fun `dark navigation tabs retain readable neutral ink on a custom white film`() {
        var optical by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        compose.setContent {
            val shape = RoundedCornerShape(0.dp)
            val backdrop = rememberCanvasBackdrop { drawRect(Color.Black) }
            CompositionLocalProvider(LocalAppearance provides Appearance(ModernBlackColorPalette,
                Typography.fallback, shape, shape, shape), LocalGlassBackdrop provides if (optical) backdrop else null) {
                GlassNavigationTabs(0, listOf(0, 1), {},
                    GlassSettings(enabled = enabled, source = GlassTintSource.Custom,
                        customColor = Color.White.toArgb(), tintStrength = 1f, film = 1f,
                        rim = 0f, blur = 0f, vibrancy = 0f, indicatorOpacity = 0f), false,
                    Modifier.size(200.dp, 56.dp)) {
                    GlassNavigationTab("Selected", R.drawable.play, true, true, Color.White, onClick = {})
                    GlassNavigationTab("Other", R.drawable.play, false, true, Color.Magenta, onClick = {})
                }
            }
        }
        fun hasInk(index: Int, ink: Color): Boolean {
            val pixels = compose.onAllNodesWithTag("horizontalNavigationTabIcon", useUnmergedTree = true)[index]
                .captureToImage().toPixelMap()
            return (0 until pixels.height).any { y -> (0 until pixels.width).any { x -> pixels[x, y] == ink } }
        }
        for (live in listOf(false, true)) {
            compose.runOnIdle { optical = live }
            assertTrue("Selected neutral glyph adapts on the actual white plate", hasInk(0, Color.Black))
            assertTrue("Chromatic tab roles stay exact", hasInk(1, Color.Magenta))
        }
        compose.runOnIdle { enabled = false }
        assertTrue("Native navigation retains the caller's original role", hasInk(0, Color.White))
    }

    @Test fun `selected white film ink follows the rendered wash throughout a held optical press`() {
        compose.setContent {
            val shape = RoundedCornerShape(0.dp)
            val backdrop = rememberCanvasBackdrop { drawRect(Color.Black) }
            CompositionLocalProvider(LocalAppearance provides Appearance(ModernBlackColorPalette.copy(text = Color.White),
                Typography.fallback, shape, shape, shape), LocalGlassBackdrop provides backdrop) {
                Box(Modifier.size(200.dp, 64.dp).testTag("pressedNavigation")) {
                    GlassNavigationTabs(0, listOf(0, 1), {},
                        GlassSettings(source = GlassTintSource.Custom, customColor = Color.White.toArgb(),
                            tintStrength = 1f, film = 1f, indicatorOpacity = 1f,
                            blur = 0f, rim = 0f, depth = 0f, amount = 0f, vibrancy = 0f),
                        false, Modifier.fillMaxSize()) {
                        GlassNavigationTab("Selected", R.drawable.play, true, true, Color.White, onClick = {})
                        GlassNavigationTab("Other", R.drawable.play, false, true, Color.Magenta, onClick = {})
                    }
                }
            }
        }
        fun assertVisibleInk(expected: Color) {
            val root = compose.onNodeWithTag("pressedNavigation")
            val rootBounds = root.fetchSemanticsNode().boundsInRoot
            val pixels = root.captureToImage().toPixelMap()
            val icon = compose.onAllNodesWithTag("horizontalNavigationTabIcon", useUnmergedTree = true)[0]
            val label = compose.onNodeWithText("Selected")
            for (node in listOf(icon, label)) {
                val bounds = node.fetchSemanticsNode().boundsInRoot
                val left = (bounds.left - rootBounds.left).toInt().coerceAtLeast(0)
                val top = (bounds.top - rootBounds.top).toInt().coerceAtLeast(0)
                val right = (bounds.right - rootBounds.left).toInt().coerceAtMost(pixels.width)
                val bottom = (bounds.bottom - rootBounds.top).toInt().coerceAtMost(pixels.height)
                assertTrue("Selected icon and label remain visible with $expected ink", (top until bottom).any { y ->
                    (left until right).any { x ->
                        val color = pixels[x, y]
                        kotlin.math.abs(color.red - expected.red) < .04f &&
                            kotlin.math.abs(color.green - expected.green) < .04f &&
                            kotlin.math.abs(color.blue - expected.blue) < .04f
                    }
                })
            }
        }
        assertVisibleInk(Color.White)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("pressedNavigation").performTouchInput {
            down(Offset(width / 4f, center.y))
        }
        compose.mainClock.advanceTimeBy(600)
        assertVisibleInk(Color.Black)
        compose.onNodeWithTag("pressedNavigation").performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertVisibleInk(Color.White)
    }

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setActiveProfile("default", context)
        context.preferences.edit().clear().commit()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
    }

    @Test fun `panel and selected puck retain live theme film in optical and fallback renderers`() {
        var palette by mutableStateOf(ColorPalette.fallback.copy(background1 = Color.Blue))
        var optical by mutableStateOf(false)
        var settings by mutableStateOf(GlassSettings(enabled = true, film = .5f,
            rim = 0f, blur = 0f, vibrancy = 0f, indicatorOpacity = .2f))
        compose.setContent {
            val shape = RoundedCornerShape(0.dp)
            val backdrop = rememberCanvasBackdrop { drawRect(Color.Black) }
            CompositionLocalProvider(
                LocalAppearance provides Appearance(palette, Typography.fallback, shape, shape, shape),
                LocalGlassBackdrop provides if (optical) backdrop else null,
            ) {
                Box(Modifier.size(160.dp, 64.dp).background(Color.Black).testTag("navigation")) {
                    GlassNavigationTabs(0, listOf(0, 1), {}, settings, false, Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        fun assertFilm() {
            val pixels = compose.onNodeWithTag("navigation").captureToImage().toPixelMap()
            val fill = if (settings.source == GlassTintSource.Custom)
                lerp(palette.background1, Color.Green, .5f).copy(alpha = palette.background1.alpha)
                else palette.background1
            // Glass role films use the slider's opacity; native alpha belongs to native rendering.
            val film = fill.copy(alpha = settings.film).compositeOver(Color.Black)
            val wash = (if (palette.isDark) Color.Black else Color.White).copy(alpha = .2f)
            val scenario = "optical=$optical source=${settings.source} film=${settings.film} base=${palette.background1}"
            assertColor(film, pixels[pixels.width * 3 / 4, pixels.height / 2], "panel $scenario")
            assertColor(wash.compositeOver(film), pixels[pixels.width / 4, pixels.height / 2], "puck $scenario")
        }
        listOf(false, true).forEach { useOptics ->
            compose.runOnIdle {
                optical = useOptics
                palette = ColorPalette.fallback.copy(background1 = Color.Blue)
            }
            listOf(GlassTintSource.None, GlassTintSource.Custom).forEach { source ->
                compose.runOnIdle {
                    settings = settings.copy(source = source, customColor = 0xFF00FF00.toInt(), tintStrength = .5f)
                }
                listOf(0f, .5f, 1f).forEach { opacity ->
                    compose.runOnIdle { settings = settings.copy(film = opacity) }
                    assertFilm()
                }
            }
            compose.runOnIdle {
                palette = palette.copy(background1 = Color.Magenta.copy(alpha = .8f), isDark = false)
                settings = settings.copy(source = GlassTintSource.None, film = .5f)
            }
            assertFilm()
        }
    }

    @Test fun `navigation disabled and master off retain the original native fill`() {
        var settings by mutableStateOf(GlassSettings(enabled = true, film = .5f, rim = 1f,
            quality = GlassQuality.Performance, indicatorOpacity = 0f, nav = false,
            source = GlassTintSource.Custom, customColor = 0xFF00FF00.toInt(), tintStrength = 1f))
        compose.setContent {
            val shape = RoundedCornerShape(16.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                ColorPalette.fallback.copy(background1 = Color.Blue), Typography.fallback, shape, shape, shape,
            )) {
                Box(Modifier.size(160.dp, 64.dp).background(Color.Black).testTag("modes")) {
                    GlassNavigationTabs(0, listOf(0, 1), {}, settings,
                        false, Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        fun assertFill(expected: Color) {
            val pixels = compose.onNodeWithTag("modes").captureToImage().toPixelMap()
            assertColor(expected, pixels[pixels.width / 4, pixels.height / 2])
            assertColor(expected, pixels[pixels.width * 3 / 4, pixels.height / 2])
            assertEquals(Color.Black, pixels[0, 0])
        }
        assertFill(Color.Blue)
        compose.runOnIdle { settings = settings.copy(enabled = false, nav = true) }
        assertFill(Color.Blue)
    }

    @Test fun `native PitchBlack navigation matches dropdown coverage and restores the dark palette`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.preferences.edit().putString(colorPaletteModeKey, ColorPaletteMode.PitchBlack.name).commit()
        val background = Color.Red
        val nativeColor = Color.Blue.copy(alpha = .7f)
        var palette by mutableStateOf(ColorPalette.fallback.copy(background0 = Color.Black, background1 = nativeColor))
        compose.setContent {
            val shape = RoundedCornerShape(0.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                palette,
                Typography.fallback, shape, shape, shape,
            )) {
                Column {
                    Box(Modifier.size(160.dp, 64.dp).background(background).testTag("native-pitch-black")) {
                        GlassNavigationTabs(0, listOf(0, 1), {}, GlassSettings(enabled = false),
                            false, Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize())
                            Box(Modifier.fillMaxSize())
                        }
                    }
                    // Same native container role used by the hamburger's DropdownMenu.
                    Box(Modifier.size(160.dp, 64.dp).background(background).testTag("dropdown-pitch-black")) {
                        Box(Modifier.fillMaxSize().background(surfaceColor(colorPalette().background0).copy(alpha = .90f)))
                    }
                }
            }
        }
        fun sample(tag: String): Color {
            val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
            return pixels[pixels.width * 3 / 4, pixels.height / 2]
        }
        assertColor(Color(0xFF1A1A1A).copy(alpha = .90f).compositeOver(background),
            sample("native-pitch-black"), "PitchBlack coverage")
        assertColor(sample("dropdown-pitch-black"), sample("native-pitch-black"), "dropdown parity")
        compose.runOnIdle {
            context.preferences.edit().putString(colorPaletteModeKey, ColorPaletteMode.Dark.name).commit()
        }
        assertColor(nativeColor.compositeOver(background), sample("native-pitch-black"), "restored Dark coverage")
        compose.runOnIdle { palette = ModernBlackColorPalette }
        assertColor(Color(0xFF1A1A1A).copy(alpha = .90f).compositeOver(background),
            sample("native-pitch-black"), "ModernBlack native coverage")
        assertColor(sample("dropdown-pitch-black"), sample("native-pitch-black"), "ModernBlack dropdown parity")
    }

    @Test fun `external parent film and content remain behind the selector at rest and throughout pressure`() {
        var parentFilm by mutableStateOf(Color.Green)
        val settings = GlassSettings(enabled = true, film = .5f, rim = 0f,
            blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f, indicatorOpacity = .2f)
        val content = Color.Red.copy(alpha = .25f)
        val wash = Color.Black.copy(alpha = .2f)
        compose.setContent {
            val shape = RoundedCornerShape(0.dp)
            val rawBackdrop = rememberCanvasBackdrop { drawRect(Color.Black) }
            val parentBackdrop = rememberLayerBackdrop()
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    ColorPalette.fallback.copy(background1 = Color.Blue, isDark = true),
                    Typography.fallback, shape, shape, shape,
                ),
                LocalGlassBackdrop provides rawBackdrop,
            ) {
                Box(Modifier.size(160.dp, 64.dp).background(Color.Black).testTag("external-parent")) {
                    // The shared header has its own film and content, unlike the local nav palette.
                    Box(Modifier.fillMaxSize().layerBackdrop(parentBackdrop)
                        .glassMaterial(settings, shape, filmColor = parentFilm)
                        .drawBehind {
                            drawRect(content, Offset(0f, size.height / 3f),
                                Size(size.width, size.height / 3f))
                        })
                    GlassNavigationTabs(0, listOf(0, 1), {}, settings, false,
                        Modifier.fillMaxSize(), drawContainer = false,
                        externalSurfaceBackdrop = parentBackdrop,
                    ) {
                        Box(Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        fun expectedParent() = content.compositeOver(
            parentFilm.copy(alpha = .5f).compositeOver(Color.Black))
        fun sample(): Pair<Color, Color> {
            val pixels = compose.onNodeWithTag("external-parent").captureToImage().toPixelMap()
            return pixels[pixels.width / 4, pixels.height / 2] to
                pixels[pixels.width * 3 / 4, pixels.height / 2]
        }
        fun assertRest(scenario: String) {
            val (selected, parent) = sample()
            assertColor(expectedParent(), parent, "parent $scenario")
            assertColor(wash.compositeOver(expectedParent()), selected, "selected $scenario")
        }
        assertRest("initial")
        // Repeated frames must not feed the selector's own wash back into its source.
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            assertRest("stable frame $it")
        }
        compose.runOnIdle { parentFilm = Color.Yellow }
        assertRest("changed parent")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("external-parent").performTouchInput {
            down(Offset(width / 4f, center.y))
        }
        fun assertPressure(scenario: String) {
            val (selected, parent) = sample()
            assertColor(expectedParent(), parent, "parent $scenario")
            // Wash and press shading may darken the parent; raw black/local blue may not replace it.
            assertTrue("red parent lost during $scenario: $selected", selected.red >= parent.red * .75f)
            assertTrue("green parent lost during $scenario: $selected", selected.green >= parent.green * .75f)
            assertEquals("local blue film during $scenario", parent.blue, selected.blue, .025f)
        }
        compose.mainClock.advanceTimeBy(64)
        assertPressure("press transition")
        compose.mainClock.advanceTimeBy(400)
        assertPressure("held press")
        compose.onNodeWithTag("external-parent").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(64)
        assertPressure("release transition")
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertRest("released")
    }

    private fun assertColor(expected: Color, actual: Color, scenario: String = "native") {
        assertEquals("red $scenario", expected.red, actual.red, .025f)
        assertEquals("green $scenario", expected.green, actual.green, .025f)
        assertEquals("blue $scenario", expected.blue, actual.blue, .025f)
        assertEquals("alpha $scenario", expected.alpha, actual.alpha, .025f)
    }
}
