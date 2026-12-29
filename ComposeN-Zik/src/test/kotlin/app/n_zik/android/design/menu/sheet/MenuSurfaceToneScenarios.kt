package app.n_zik.android.design.menu.sheet

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.feature.library.songs.menu.SongMenuSurface
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.DefaultLightColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.ModernBlackColorPalette
import app.n_zik.android.design.styling.PureBlackColorPalette
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.dynamicColorPaletteOf
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.preferences

internal class MenuSurfaceToneScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val elevatedPitchBlack: Color,
    private val recessedPitchBlack: Color,
) {

    private data class Fixture(
        val name: String,
        val palette: ColorPalette,
        val mode: ColorPaletteMode = ColorPaletteMode.Dark,
        val pitchBlack: Boolean = false,
    )

    private val fixtures = listOf(
        Fixture("dark", DefaultDarkColorPalette),
        Fixture("light", DefaultLightColorPalette, ColorPaletteMode.Light),
        Fixture("dynamic", dynamicColorPaletteOf(Color(0xFF3278AB), true)),
        Fixture("custom", ColorPalette.fallback.copy(background0 = Color(0xFF391D47), background1 = Color(0xFF693875))),
        Fixture("pitch mode", DefaultDarkColorPalette.copy(), ColorPaletteMode.PitchBlack, true),
        Fixture("pure black identity", PureBlackColorPalette, pitchBlack = true),
        Fixture("modern black identity", ModernBlackColorPalette, pitchBlack = true),
    )

    fun `standalone list and grid retain separate translucent theme surfaces`() {
        val selectedGrid = mutableStateOf(true)
        val backdrop = Color(0xFF00C853)
        val palette = ColorPalette.fallback.copy(
            background0 = Color(0xFF391D47), background1 = Color(0xFF693875),
        )
        val shape = RoundedCornerShape(24.dp)
        val appearance = Appearance(
            colorPalette = palette, typography = Typography.fallback,
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        )
        context.preferences.edit().putBoolean(glassEnabledKey, true).commit()
        composeRule.setContent {
            key(selectedGrid.value) {
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    Box(Modifier.size(300.dp).background(backdrop).testTag("standalone-menu")) {
                        if (selectedGrid.value) {
                            GridMenu.Menu(showDragHandle = false,
                                headerTrailing = { Box(Modifier.size(48.dp)) }) {}
                        } else {
                            ListMenu.Menu(showDragHandle = false,
                                headerTrailing = { Box(Modifier.size(48.dp)) }) {}
                        }
                    }
                }
            }
        }
        for (grid in listOf(true, false)) {
            composeRule.runOnIdle { selectedGrid.value = grid }
            val pixels = composeRule.onNodeWithTag("standalone-menu").captureToImage().toPixelMap()
            val x = pixels.width / 4
            val header = pixels[x, pixels.height / 10].toArgb()
            val body = pixels[x, pixels.height / 2].toArgb()
            assertNotEquals("grid=$grid: original theme tones remain distinct", header, body)
            assertNotEquals("grid=$grid: header is translucent", palette.background1.toArgb(), header)
            assertNotEquals("grid=$grid: body is translucent", palette.background0.toArgb(), body)
            assertEquals("grid=$grid: user roundness clips shared surface", backdrop.toArgb(), pixels[1, 1].toArgb())
        }
    }

    fun `song header and both action layouts retain translucent theme tones and original divider`() {
        val selected = mutableStateOf(true to true)
        val backdrop = Color(0xFF00C853)
        val palette = ColorPalette.fallback.copy(
            background0 = Color(0xFF391D47), background1 = Color(0xFF693875),
        )
        val shape = RoundedCornerShape(32.dp)
        val appearance = Appearance(
            colorPalette = palette, typography = Typography.fallback,
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        )
        context.preferences.edit().putBoolean(glassEnabledKey, true).commit()
        composeRule.setContent {
            val (grid, glass) = selected.value
            key(grid, glass) {
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    Box(Modifier.size(300.dp).background(backdrop).testTag("song-menu")) {
                        SongMenuSurface(header = { Box(Modifier.fillMaxWidth().height(60.dp)) }) {
                            if (grid) GridMenu.Menu(showDragHandle = false, drawSurface = false) {}
                            else ListMenu.Menu(showDragHandle = false, drawSurface = false) {}
                        }
                    }
                }
            }
        }
        for (glass in listOf(true, false)) {
            for (grid in listOf(true, false)) {
                composeRule.runOnIdle {
                    context.preferences.edit().putBoolean(glassEnabledKey, glass).commit()
                    selected.value = grid to glass
                }
                val pixels = composeRule.onNodeWithTag("song-menu").captureToImage().toPixelMap()
                val x = pixels.width / 4
                val header = pixels[x, pixels.height / 10].toArgb()
                val body = pixels[x, pixels.height / 2].toArgb()
                if (glass) {
                    assertNotEquals("grid=$grid: preserve theme header and body tones", header, body)
                    assertNotEquals("grid=$grid: header stays translucent", palette.background1.toArgb(), header)
                    assertNotEquals("grid=$grid: body stays translucent", palette.background0.toArgb(), body)
                    val boundary = (pixels.height * .18f).toInt()..(pixels.height * .23f).toInt()
                    assertTrue("grid=$grid: original divider remains visible", boundary.any { y ->
                        pixels[x, y].toArgb() !in setOf(header, body)
                    })
                    assertEquals("configured corner clips entire sheet", backdrop.toArgb(), pixels[1, 1].toArgb())
                } else {
                    assertEquals("legacy header", palette.background1.toArgb(), header)
                    assertEquals("legacy body", palette.background0.toArgb(), body)
                }
            }
        }
    }

    fun `normal headers and headerless menus retain rounded top clipping over a backdrop`() {
        val selected = mutableStateOf(true to true)
        val backdrop = Color(0xFF00C853)
        val palette = ColorPalette.fallback.copy(
            background0 = Color(0xFF391D47),
            background1 = Color(0xFF693875),
        )
        val shape = RoundedCornerShape(32.dp)
        val appearance = Appearance(
            colorPalette = palette,
            typography = Typography.fallback,
            thumbnailShape = shape,
            uiRoundnessShape = shape,
            artistThumbnailShape = shape,
        )
        context.preferences.edit().putString(colorPaletteModeKey, ColorPaletteMode.Dark.name).commit()
        composeRule.setContent {
            val (grid, hasHeader) = selected.value
            key(grid, hasHeader) {
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    Box(Modifier.size(300.dp).background(backdrop).testTag("rounded-menu")) {
                        if (grid) {
                            GridMenu.Menu(showDragHandle = hasHeader, title = if (hasHeader) "Menu title" else null) {}
                        } else {
                            ListMenu.Menu(showDragHandle = hasHeader, title = if (hasHeader) "Menu title" else null) {}
                        }
                    }
                }
            }
        }

        for (grid in listOf(true, false)) {
            for (hasHeader in listOf(true, false)) {
                composeRule.runOnIdle { selected.value = grid to hasHeader }
                val pixels = composeRule.onNodeWithTag("rounded-menu").captureToImage().toPixelMap()
                val label = "grid=$grid, header=$hasHeader"
                assertEquals("$label: clipped top left", backdrop.toArgb(), pixels[1, 1].toArgb())
                assertEquals("$label: clipped top right", backdrop.toArgb(), pixels[pixels.width - 2, 1].toArgb())
                assertEquals(
                    "$label: top tone outside title and handle",
                    (if (hasHeader) palette.background1 else palette.background0).toArgb(),
                    pixels[pixels.width / 4, pixels.height / 20].toArgb(),
                )
                assertEquals("$label: body", palette.background0.toArgb(), pixels[pixels.width / 2, pixels.height / 3].toArgb())
                assertEquals("$label: square bottom container", palette.background0.toArgb(), pixels[1, pixels.height - 2].toArgb())
            }
        }
    }

    fun verifySurfaces(grid: Boolean) {
        val selected = mutableStateOf(fixtures.first() to true)
        context.preferences.edit().putString(colorPaletteModeKey, fixtures.first().mode.name).commit()
        composeRule.setContent {
            val (fixture, hasHeader) = selected.value
            key(fixture.name, hasHeader) {
                val shape = RoundedCornerShape(0.dp)
                val appearance = Appearance(
                    colorPalette = fixture.palette,
                    typography = Typography.fallback,
                    thumbnailShape = shape,
                    uiRoundnessShape = shape,
                    artistThumbnailShape = shape,
                )
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    Box(Modifier.size(300.dp).testTag("menu")) {
                        if (grid) {
                            GridMenu.Menu(
                                showDragHandle = false,
                                headerTrailing = if (hasHeader) { { Box(Modifier.size(48.dp)) } } else null,
                            ) {}
                        } else {
                            ListMenu.Menu(
                                showDragHandle = false,
                                headerTrailing = if (hasHeader) { { Box(Modifier.size(48.dp)) } } else null,
                            ) {}
                        }
                    }
                }
            }
        }

        for (fixture in fixtures) {
            if (!fixture.pitchBlack) {
                assertNotEquals(fixture.name, fixture.palette.background0, fixture.palette.background1)
            }
            for (hasHeader in listOf(true, false)) {
                composeRule.runOnIdle {
                    context.preferences.edit().putString(colorPaletteModeKey, fixture.mode.name).commit()
                    selected.value = fixture to hasHeader
                }
                val pixels = composeRule.onNodeWithTag("menu").captureToImage().toPixelMap()
                val body = if (fixture.pitchBlack) recessedPitchBlack else fixture.palette.background0
                val header = if (fixture.pitchBlack) elevatedPitchBlack else fixture.palette.background1
                assertEquals(
                    "${fixture.name}, header=$hasHeader: body",
                    body.toArgb(), pixels[pixels.width / 2, pixels.height / 3].toArgb(),
                )
                assertEquals(
                    "${fixture.name}, header=$hasHeader: top",
                    (if (hasHeader) header else body).toArgb(),
                    pixels[pixels.width / 2, pixels.height / 20].toArgb(),
                )
            }
        }
    }
}
