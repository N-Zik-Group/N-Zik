package app.n_zik.android.components.player

import android.os.Looper
import androidx.compose.foundation.interaction.MutableInteractionSource
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import app.n_zik.android.R
import app.n_zik.android.enums.ColorPaletteMode
import app.n_zik.android.enums.ColorPaletteName
import app.n_zik.android.utils.colorPaletteModeKey
import app.n_zik.android.utils.colorPaletteNameKey
import app.n_zik.android.components.glass.glassFilmColor
import app.n_zik.android.enums.FontType
import app.n_zik.android.enums.PlayerPlayButtonType
import app.n_zik.android.ui.screens.player.components.controls.ControlsEssential
import app.n_zik.android.ui.screens.player.components.controls.ControlsModern
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.ColorPalette
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import app.n_zik.android.utils.preferences
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassAreaMode
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.GlassContextArea
import app.n_zik.android.components.glass.GlassQuality
import app.n_zik.android.components.glass.LocalGlassPreviewSettings
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import app.n_zik.android.components.glass.LocalNeutralForegroundOverride
import app.n_zik.android.components.glass.SurfaceForegroundContent
import app.n_zik.android.components.glass.contrastAgainst
import app.n_zik.android.components.glass.LocalGlassBackdrop
import app.n_zik.android.components.glass.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.glassEnabledKey
import app.n_zik.android.playback.services.PlayerServiceModern
import io.mockk.verify
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import android.content.SharedPreferences

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal class PlayerTransportMaterialScenarios(
    private val compose: ComposeContentTestRule,
    private val player: Player,
    private val binder: PlayerServiceModern.Binder,
    private val preferences: SharedPreferences,
) {

    fun `native ribbed press keeps artwork and ripple inside the actual silhouette`() {
        preferences.edit().putBoolean(glassEnabledKey, false).commit()
        compose.setContent {
            AppearanceProvider {
                Row(Modifier.background(Color.Black)) {
                    ControlsModern(binder.player, binder, { 0L }, 1f, false, false,
                        PlayerPlayButtonType.CircularRibbed, false, {}, DefaultDarkColorPalette)
                }
            }
        }
        val play = compose.onAllNodes(hasClickAction())[1]
        play.performTouchInput { down(center) }
        val pixels = play.captureToImage().toPixelMap()
        assertEquals(Color.Black, pixels[0, 0])
        assertEquals(Color.Black, pixels[pixels.width - 1, pixels.height - 1])
        play.performTouchInput { up() }
        verify(exactly = 1) { binder.gracefulPlay() }
    }

    fun `ribbed and ordinary passive material route live player backdrop and respect area modes`() {
        val sceneColor = mutableStateOf(Color.Red)
        val playerSceneAvailable = mutableStateOf(true)
        val mode = mutableStateOf(GlassAreaMode.GlassOnly)
        val settings = GlassSettings(film = 0f, rim = 0f, blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f)
        compose.setContent {
            AppearanceProvider {
                val scene = rememberCanvasBackdrop { drawRect(sceneColor.value) }
                val wrongScene = rememberCanvasBackdrop { drawRect(Color.Green) }
                CompositionLocalProvider(LocalGlassBackdrop provides wrongScene, LocalGlassContainerBackdrop provides if (playerSceneAvailable.value) scene else null) {
                    val configured = settings.copy(areaModes = mapOf(GlassArea.ActionButtons to mode.value))
                    Row(Modifier.background(Color.Black)) {
                        Box(Modifier.size(60.dp).testTag("ordinary").playerTransportSurface(Color.White, settings = configured))
                        Box(Modifier.size(100.dp).testTag("ribbed")) {
                            PlayerTransportRibbedSurface(Color.White, settings = configured)
                        }
                    }
                }
            }
        }
        for (color in listOf(Color.Red, Color.Blue)) {
            compose.runOnIdle { sceneColor.value = color }
            for (tag in listOf("ordinary", "ribbed")) {
                val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
                val actual = pixels[pixels.width / 2, pixels.height / 2]
                assertEquals(color.red, actual.red, .08f)
                assertEquals(color.blue, actual.blue, .08f)
                if (tag == "ribbed") assertEquals(Color.Black, pixels[0, 0])
            }
        }
        compose.runOnIdle { mode.value = GlassAreaMode.Disabled }
        val cleared = compose.onNodeWithTag("ribbed").captureToImage().toPixelMap()
        assertEquals(Color.Black, cleared[50, 50])
        compose.runOnIdle { mode.value = GlassAreaMode.GlassOnly; playerSceneAvailable.value = false }
        for (tag in listOf("ordinary", "ribbed")) {
            val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
            assertEquals(Color.Black, pixels[pixels.width / 2, pixels.height / 2])
        }
    }

    fun `transport retains native RGB while film alone controls coverage in live and tint renderers`() {
        val film = mutableStateOf(0f)
        val material = mutableStateOf(true)
        val native = mutableStateOf(Color.Red.copy(alpha = .2f))
        val quality = mutableStateOf(GlassQuality.Performance)
        var nativeFill = Color.Unspecified
        var contrastPlate = Color.Unspecified
        var expectedPlate = Color.Unspecified
        compose.setContent {
            AppearanceProvider {
                val shape = RoundedCornerShape(0.dp)
                val scene = rememberCanvasBackdrop { drawRect(Color.Blue) }
                val settings = GlassSettings(quality = quality.value, film = film.value, rim = 0f,
                    blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f,
                    areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.Disabled),
                    contextModes = mapOf(GlassContextArea(GlassScope.PlayerTransport, GlassArea.ActionButtons) to
                        if (material.value) GlassAreaMode.GlassOnly else GlassAreaMode.Disabled))
                nativeFill = playerTransportNativeFill(native.value, settings)
                contrastPlate = playerTransportPlate(settings, native.value)
                expectedPlate = glassFilmColor(settings, native.value, menu = false)
                CompositionLocalProvider(LocalGlassContainerBackdrop provides scene) {
                    Row(Modifier.background(Color.Blue)) {
                        Box(Modifier.size(60.dp).testTag("transport.film")
                            .playerTransportFilledBackground(native.value, shape, settings))
                        Box(Modifier.size(60.dp).testTag("essential.film")
                            .playerTransportPlayBackground(PlayerPlayButtonType.Default, native.value, settings))
                        Box(Modifier.size(100.dp).testTag("ribbed.film")) {
                            PlayerTransportRibbedSurface(native.value, settings = settings)
                        }
                    }
                }
            }
        }
        fun center(tag: String): Color {
            val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 2]
        }
        for (renderer in listOf(GlassQuality.Performance, GlassQuality.Balanced)) {
            for (role in listOf(Color.Red, Color.Black, Color.Gray)) {
                for (alpha in listOf(.1f, .95f, 1f)) for (opacity in listOf(0f, .5f, 1f)) {
                    compose.runOnIdle { quality.value = renderer; native.value = role.copy(alpha = alpha); film.value = opacity }
                    val expected = role.copy(alpha = opacity).compositeOver(Color.Blue)
                    for (tag in listOf("transport.film", "essential.film", "ribbed.film")) {
                        val actual = center(tag)
                        assertEquals("$tag red", expected.red, actual.red, .02f)
                        assertEquals("$tag green", expected.green, actual.green, .02f)
                        assertEquals("$tag blue", expected.blue, actual.blue, .02f)
                    }
                    compose.runOnIdle {
                        assertEquals(Color.Transparent, nativeFill)
                        assertEquals(expectedPlate, contrastPlate)
                    }
                }
            }
        }
        compose.runOnIdle { material.value = false; native.value = Color.Red.copy(alpha = .2f) }
        for (tag in listOf("transport.film", "essential.film")) {
            val expected = native.value.compositeOver(Color.Blue)
            val actual = center(tag)
            assertEquals(expected.red, actual.red, .02f)
            assertEquals(expected.green, actual.green, .02f)
            assertEquals(expected.blue, actual.blue, .02f)
        }
        compose.runOnIdle { assertEquals(native.value, nativeFill); assertEquals(native.value, contrastPlate) }
    }

    fun `actual Glass play and skip glyphs contrast with their painted plates over bright artwork`() {
        preferences.edit().putString(colorPaletteNameKey, ColorPaletteName.Default.name)
            .putString(colorPaletteModeKey, ColorPaletteMode.Light.name).commit()
        val modern = mutableStateOf(true)
        val style = mutableStateOf(PlayerPlayButtonType.Default)
        val quality = mutableStateOf(GlassQuality.Performance)
        // Light semantic ink and bright artwork deliberately disagree with the native dark plates.
        val palette = DefaultDarkColorPalette.copy(isDark = false, text = Color.Black,
            iconButtonPlayer = Color.Black, background1 = Color.Black, background2 = Color.Black,
            background4 = Color.Black)
        compose.setContent {
            AppearanceProvider(palette) {
                val scene = rememberCanvasBackdrop { drawRect(Color.White) }
                val settings = GlassSettings(quality = quality.value, film = 1f, rim = 0f,
                    blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f)
                CompositionLocalProvider(LocalGlassPreviewSettings provides settings,
                    LocalGlassContainerBackdrop provides scene,
                    LocalNeutralForegroundOverride provides Color.Black) {
                    SurfaceForegroundContent(Color.White) {
                        Row(Modifier.background(Color.White)) {
                            if (modern.value) ControlsModern(binder.player, binder, { 0L }, 1f, false, false,
                                style.value, false, {}, palette)
                            else ControlsEssential(binder.player, binder, { 0L }, 1f, false, null, "plate-contrast-test",
                                style.value, false, true, {}, palette)
                        }
                    }
                }
            }
        }
        for (renderer in listOf(GlassQuality.Performance, GlassQuality.Balanced)) {
            for (variant in listOf(true, false)) {
                for (type in listOf(PlayerPlayButtonType.Default, PlayerPlayButtonType.CircularRibbed)) {
                    compose.runOnIdle { quality.value = renderer; modern.value = variant; style.value = type }
                    val first = if (variant) 0 else 1
                    for (index in first..first + 2) {
                        val pixels = compose.onAllNodes(hasClickAction())[index].captureToImage().toPixelMap()
                        val plate = pixels[pixels.width / 4, pixels.height / 2]
                        val glyphPixels = buildList {
                            for (y in pixels.height * 2 / 5 until pixels.height * 3 / 5) {
                                for (x in pixels.width * 2 / 5 until pixels.width * 3 / 5) add(pixels[x, y])
                            }
                        }
                        val glyph = if (plate.luminance() < .5f) glyphPixels.maxBy { it.luminance() }
                            else glyphPixels.minBy { it.luminance() }
                        assertTrue("$renderer Modern=$variant $type action=$index painted glyph contrast",
                            contrastAgainst(glyph, plate) >= 3f)
                        if (variant || index == first + 1) {
                            assertEquals("Native dark plate must actually be painted", Color.Black, plate)
                            assertTrue("Dark own plate must keep a light glyph despite the parent's black neutral",
                                glyph.luminance() > .7f)
                        }
                    }
                }
            }
        }
    }

    fun `actual Modern translucent plates retain native color without filled shadow pollution`() {
        preferences.edit().putString(colorPaletteNameKey, ColorPaletteName.Default.name)
            .putString(colorPaletteModeKey, ColorPaletteMode.Light.name).commit()
        val backdrop = Color(0xFFFFC9DB)
        val native = mutableStateOf(Color(0xFFFFDDE7))
        val film = mutableStateOf(0f)
        val style = mutableStateOf(PlayerPlayButtonType.Default)
        val quality = mutableStateOf(GlassQuality.Performance)
        var expectedPlate = Color.Unspecified
        compose.setContent {
            val palette = DefaultDarkColorPalette.copy(isDark = false, text = Color.Black,
                iconButtonPlayer = Color.Black, background2 = native.value)
            AppearanceProvider(palette) {
                val scene = rememberCanvasBackdrop { drawRect(backdrop) }
                val settings = GlassSettings(quality = quality.value, film = film.value, rim = 0f,
                    blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f)
                expectedPlate = glassFilmColor(settings, native.value.copy(alpha = .95f), menu = false)
                    .compositeOver(backdrop)
                CompositionLocalProvider(LocalGlassPreviewSettings provides settings,
                    LocalGlassContainerBackdrop provides scene,
                    LocalNeutralForegroundOverride provides Color.Black) {
                    SurfaceForegroundContent(backdrop) {
                        Row(Modifier.background(backdrop)) {
                            ControlsModern(binder.player, binder, { 0L }, 1f, false, false,
                                style.value, false, {}, palette)
                        }
                    }
                }
            }
        }
        for (renderer in listOf(GlassQuality.Performance, GlassQuality.Balanced)) {
            for (role in listOf(Color(0xFFFFDDE7), Color.Black)) {
                for (opacity in listOf(0f, .5f)) {
                    for (type in listOf(PlayerPlayButtonType.Default, PlayerPlayButtonType.CircularRibbed)) {
                        compose.runOnIdle {
                            quality.value = renderer; native.value = role; film.value = opacity; style.value = type
                        }
                        for (index in 0..2) {
                            val pixels = compose.onAllNodes(hasClickAction())[index].captureToImage().toPixelMap()
                            val plate = pixels[pixels.width / 4, pixels.height / 2]
                            val label = "$renderer $type film=$opacity role=$role action=$index"
                            assertEquals("$label red plate", expectedPlate.red, plate.red, .025f)
                            assertEquals("$label green plate", expectedPlate.green, plate.green, .025f)
                            assertEquals("$label blue plate", expectedPlate.blue, plate.blue, .025f)
                            val glyphPixels = buildList {
                                for (y in pixels.height * 2 / 5 until pixels.height * 3 / 5) {
                                    for (x in pixels.width * 2 / 5 until pixels.width * 3 / 5) add(pixels[x, y])
                                }
                            }
                            val glyph = glyphPixels.maxBy { contrastAgainst(it, plate) }
                            assertTrue("$label visible glyph", contrastAgainst(glyph, plate) >= 3f)
                        }
                    }
                }
            }
        }
    }

    fun `Modern shadow darkens the outside while translucent interiors stay clear`() {
        preferences.edit().putString(colorPaletteNameKey, ColorPaletteName.Default.name)
            .putString(colorPaletteModeKey, ColorPaletteMode.Light.name).commit()
        val backdrop = Color(0xFFFFC9DB)
        val role = Color(0xFFFFDDE7)
        val enabled = mutableStateOf(true)
        val film = mutableStateOf(0f)
        val quality = mutableStateOf(GlassQuality.Performance)
        val style = mutableStateOf(PlayerPlayButtonType.Default)
        var expectedPlate = Color.Unspecified
        compose.setContent {
            val palette = DefaultDarkColorPalette.copy(isDark = false, text = Color.Black,
                iconButtonPlayer = Color.Black, background2 = role)
            AppearanceProvider(palette) {
                val scene = rememberCanvasBackdrop { drawRect(backdrop) }
                val settings = GlassSettings(enabled = enabled.value, quality = quality.value,
                    film = film.value, rim = 0f, blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f)
                expectedPlate = glassFilmColor(settings, role.copy(alpha = .95f), menu = false)
                    .compositeOver(backdrop)
                CompositionLocalProvider(LocalGlassPreviewSettings provides settings,
                    LocalGlassContainerBackdrop provides scene) {
                    SurfaceForegroundContent(backdrop) {
                        Row(Modifier.testTag("modern.shadow.host").background(backdrop).padding(20.dp)) {
                            ControlsModern(binder.player, binder, { 0L }, 1f, false, false,
                                style.value, false, {}, palette)
                        }
                    }
                }
            }
        }
        fun outsideAndPlate(): Pair<Color, Color> {
            val host = compose.onNodeWithTag("modern.shadow.host")
            val hostBounds = host.fetchSemanticsNode().boundsInRoot
            val control = compose.onAllNodes(hasClickAction())[0].fetchSemanticsNode().boundsInRoot
            val pixels = host.captureToImage().toPixelMap()
            val y = (control.center.y - hostBounds.top).toInt()
            val outsideX = (control.left - hostBounds.left - 3f).toInt()
            val insideX = (control.left - hostBounds.left + control.width / 4f).toInt()
            return pixels[outsideX, y] to pixels[insideX, y]
        }
        for (renderer in listOf(GlassQuality.Performance, GlassQuality.Balanced)) {
            for (opacity in listOf(0f, .5f)) {
                for (type in listOf(PlayerPlayButtonType.Default, PlayerPlayButtonType.CircularRibbed)) {
                    compose.runOnIdle { quality.value = renderer; film.value = opacity; style.value = type }
                    val (outside, plate) = outsideAndPlate()
                    val label = "$renderer $type film=$opacity"
                    assertTrue("$label slight shadow outside silhouette", outside.red < backdrop.red - .005f)
                    assertTrue("$label shadow stays gentle", outside.red > backdrop.red - .2f)
                    assertEquals("$label unchanged interior red", expectedPlate.red, plate.red, .025f)
                    assertEquals("$label unchanged interior green", expectedPlate.green, plate.green, .025f)
                    assertEquals("$label unchanged interior blue", expectedPlate.blue, plate.blue, .025f)
                }
            }
        }
        compose.runOnIdle { enabled.value = false }
        val (nativeShadow, _) = outsideAndPlate()
        assertTrue("Native mode retains its outside shadow", nativeShadow.red < backdrop.red - .005f)
    }

    fun `actual Essential and Modern play plates are black in PureBlack mode with a colored nonblack palette`() {
        preferences.edit().putBoolean(glassEnabledKey, false)
            .putString(colorPaletteNameKey, ColorPaletteName.Default.name)
            .putString(colorPaletteModeKey, ColorPaletteMode.PureBlack.name).commit()
        val modern = mutableStateOf(false)
        val style = mutableStateOf(PlayerPlayButtonType.Default)
        val palette = DefaultDarkColorPalette.copy(background1 = Color.Red, background2 = Color.Green,
            background4 = Color.Blue, text = Color.Cyan, accent = Color.Cyan)
        compose.setContent {
            AppearanceProvider(palette) {
                Row(Modifier.background(Color.Magenta)) {
                    if (modern.value) ControlsModern(binder.player, binder, { 0L }, 1f, false, false,
                        style.value, false, {}, palette)
                    else ControlsEssential(binder.player, binder, { 0L }, 1f, false, null, "pure-black-test",
                        style.value, false, true, {}, palette)
                }
            }
        }
        for (variant in listOf(false, true)) {
            for (type in listOf(PlayerPlayButtonType.Default, PlayerPlayButtonType.CircularRibbed)) {
                compose.runOnIdle { modern.value = variant; style.value = type }
                val pixels = compose.onAllNodes(hasClickAction())[if (variant) 1 else 2]
                    .captureToImage().toPixelMap()
                // Sample inside the native plate, away from the central glyph and ribbed edge.
                val actual = pixels[pixels.width / 4, pixels.height / 2]
                assertEquals("Modern=$variant style=$type actual inner plate", Color.Black, actual)
            }
        }
    }

    fun `Modern ribbed background gate follows transport override independently of shared actions`() {
        val sharedMode = mutableStateOf(GlassAreaMode.GlassOnly)
        compose.setContent {
            AppearanceProvider {
                val settings = GlassSettings(quality = GlassQuality.Performance, film = 0f, rim = 0f,
                    areaModes = mapOf(GlassArea.ActionButtons to sharedMode.value),
                    contextModes = mapOf(GlassContextArea(GlassScope.PlayerTransport, GlassArea.ActionButtons) to
                        GlassAreaMode.GlassOnly))
                CompositionLocalProvider(LocalGlassPreviewSettings provides settings) {
                    Row(Modifier.background(Color.White)) {
                        ControlsModern(binder.player, binder, { 0L }, 1f, false, false,
                            PlayerPlayButtonType.CircularRibbed, false, {}, DefaultDarkColorPalette)
                    }
                }
            }
        }
        val play = compose.onAllNodes(hasClickAction())[1]
        val baseline = play.captureToImage().toPixelMap()
        compose.runOnIdle { sharedMode.value = GlassAreaMode.Disabled }
        val overridden = play.captureToImage().toPixelMap()
        assertEquals(baseline.width, overridden.width)
        assertEquals(baseline.height, overridden.height)
        for (y in 0 until baseline.height) for (x in 0 until baseline.width) {
            assertEquals("Transport override at $x,$y", baseline[x, y], overridden[x, y])
        }
    }

    fun `small transport draws one bounded highlight and keeps its native hit slot fixed`() {
        preferences.edit().putBoolean(glassEnabledKey, true).commit()
        val source = MutableInteractionSource()
        var clicks = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.size(80.dp).background(Color.Black).testTag("feedback.host"), contentAlignment = Alignment.Center) {
                    PlayerTransportSmallControl("feedback", interactionSource = source, settings = GlassSettings(
                        film = 0f, rim = 0f, blur = 0f, tintStrength = 0f)) {
                        PlayerTransportIconButton({ clicks++ }, app.n_zik.android.R.drawable.play,
                            Color.Transparent, source, Modifier.size(26.dp).testTag("feedback.icon"))
                    }
                }
            }
        }
        val icon = compose.onNodeWithTag("feedback.icon")
        val originalBounds = icon.fetchSemanticsNode().boundsInRoot
        icon.performTouchInput { down(center) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(300)
        assertEquals(originalBounds, icon.fetchSemanticsNode().boundsInRoot)
        val pixels = compose.onNodeWithTag("feedback.host").captureToImage().toPixelMap()
        val center = pixels[pixels.width / 2, pixels.height / 2]
        assertTrue("One highlight paints once across surface and glyph", center.red > .15f && center.red < .30f)
        assertEquals("Highlight cannot cover the surrounding touch space", Color.Black,
            pixels[2, pixels.height / 2])
        assertEquals("Rounded pane corners stay outside the highlight", Color.Black,
            pixels[pixels.width / 2 - 24, pixels.height / 2 - 24])
        icon.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1500)
        compose.runOnIdle { assertEquals(1, clicks) }
        compose.onAllNodes(hasClickAction())[0].performTouchInput { click(Offset(1f, this.center.y)) }
        compose.mainClock.advanceTimeBy(1500)
        compose.runOnIdle { assertEquals("The enlarged canvas edge is actionable", 2, clicks) }
    }

    fun `small transport controls keep the contour envelope in contour only mode`() {
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.size(70.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                    PlayerTransportSmallControl("contour", settings = GlassSettings(
                        areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.ContourOnly))) {
                        Box(Modifier.size(26.dp).testTag("contour.slot"))
                    }
                }
            }
        }
        compose.onNodeWithTag("player.transport.contour.material")
            .assertWidthIsEqualTo(46.dp).assertHeightIsEqualTo(46.dp)
        compose.onNodeWithTag("contour.slot").assertWidthIsEqualTo(26.dp).assertHeightIsEqualTo(26.dp)
    }

    fun `small surface has one uniform film across glyph slot and overdraw`() {
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.size(70.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                    PlayerTransportSmallControl("fixture", settings = GlassSettings(
                        film = .5f, rim = 0f, tintStrength = 0f, blur = 0f)) {
                        Box(Modifier.size(26.dp))
                    }
                }
            }
        }
        val material = compose.onNodeWithTag("player.transport.fixture.material")
            .assertWidthIsEqualTo(46.dp).assertHeightIsEqualTo(46.dp)
        val pixels = material.captureToImage().toPixelMap()
        val center = pixels[pixels.width / 2, pixels.height / 2]
        val overdraw = pixels[4, pixels.height / 2]
        assertEquals(center.red, overdraw.red, .02f)
        assertEquals(center.green, overdraw.green, .02f)
        assertEquals(center.blue, overdraw.blue, .02f)
    }

    @Composable fun AppearanceProvider(palette: ColorPalette = DefaultDarkColorPalette,
        content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        CompositionLocalProvider(LocalAppearance provides Appearance(
            colorPalette = palette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        ), content = content)
    }
}
