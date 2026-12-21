package app.n_zik.android.feature.player.components.artwork

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils.colorToHSL
import androidx.palette.graphics.Palette
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.design.styling.dynamicColorPaletteOf
import app.n_zik.android.design.styling.hsl

// JUnit invokes these tests synchronously while the artwork facade suspends on the media dispatcher.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
internal class CoverPaletteExtractorTest : CoverPaletteExtractorTestBase() {
    @Test
    fun `shared artwork builds the capped palette from the dominant swatch`() = runBlocking {
        for (isDark in listOf(true, false)) {
            // Solid blue bitmap: every swatch is the same color, so the expected palette is exact.
            val bitmap = solidBitmap(android.graphics.Color.rgb(30, 120, 200))
            val dominant = Palette.from(bitmap).maximumColorCount(8).generate().getDominantColor(0)
            val dominantHsl = FloatArray(3)
            colorToHSL(dominant, dominantHsl)

            val result = SharedArtworkColors.fromBitmap(bitmap)?.display(isDark, keepDark = false)?.palette

            assertNotNull("expected a dominant-based palette for a solid bitmap (isDark=$isDark)", result)
            assertEquals(dynamicColorPaletteOf(dominantHsl, isDark), result)
        }
    }

    @Test
    fun `artwork accent keeps the dominant hue with capped saturation and fixed lightness`() = runBlocking {
        val bitmap = solidBitmap(android.graphics.Color.rgb(200, 30, 30))

        val result = SharedArtworkColors.fromBitmap(bitmap)?.display(isDark = false, keepDark = false)?.palette

        assertNotNull(result)
        val accent = checkNotNull(result).accent.hsl
        // rgb(200, 30, 30) -> HSL(0, ~0.739, ~0.451): accent caps saturation at 0.5, fixed lightness 0.5
        assertEquals(0f, accent.hue, 5f)
        assertEquals(0.5f, accent.saturation, 0.01f)
        assertEquals(0.5f, accent.lightness, 0.01f)
    }

    @Test
    fun `flat match song cover background equals the dominant swatch color`() = runBlocking {
        // Reddish (hue ~0); solid bitmap -> every swatch is the bitmap color.
        val bitmap = solidBitmap(android.graphics.Color.rgb(200, 30, 30))
        val snapshot = requireNotNull(SharedArtworkColors.fromBitmap(bitmap))
        val colors = requireNotNull(snapshot.display(isDark = false, keepDark = false).colors)
        val swatchHsl = FloatArray(3)
        colorToHSL(colors.dominant, swatchHsl)
        val hue = swatchHsl[0]
        val saturation = swatchHsl[1]
        val lightness = swatchHsl[2]
        // Solid reddish bitmap yields a saturated swatch (S >= 0.1), so the dark-theme
        // saturation boost applies in the expectations below
        assertTrue("expected a saturated swatch for a solid reddish bitmap", saturation >= 0.1f)

        // Dark theme: saturation +0.35 (the swatch is saturated) clamped at 1.0, lightness kept,
        // then RGB x0.5
        val dark = requireNotNull(snapshot.display(isDark = true, keepDark = false).background)
        val expectedDark = hslToRgb(hue, saturation + 0.35f, lightness, darken = 0.5f)
        assertEquals(expectedDark.red, dark.red, 0.01f)
        assertEquals(expectedDark.green, dark.green, 0.01f)
        assertEquals(expectedDark.blue, dark.blue, 0.01f)

        // Light theme: no saturation boost, lightness raised to at least 0.5, no darkening
        val light = requireNotNull(snapshot.display(isDark = false, keepDark = false).background)
        val expectedLight = hslToRgb(hue, saturation, lightness.coerceAtLeast(0.5f), darken = 1f)
        assertEquals(expectedLight.red, light.red, 0.01f)
        assertEquals(expectedLight.green, light.green, 0.01f)
        assertEquals(expectedLight.blue, light.blue, 0.01f)
    }

    @Test
    fun `m3eSaturate boosts saturation by 0_35 in dark theme when the input is saturated`() {
        // rgb(200, 30, 30) -> HSL(0, ~0.739, ~0.451); 0.739 + 0.35 > 1, so S is clamped to 1.0
        val result = m3eSaturate(android.graphics.Color.rgb(200, 30, 30), lightTheme = false)

        val hsl = result.hsl
        assertEquals(0f, hsl.hue, 5f)
        assertEquals(1f, hsl.saturation, 0.01f)
        assertEquals(0.451f, hsl.lightness, 0.01f)
    }

    @Test
    fun `m3eSaturate leaves low-saturation colors untouched in dark theme`() {
        // rgb(128, 126, 124) -> HSL(~30, ~0.016, ~0.494); S < 0.1 -> no boost, L unchanged
        val result = m3eSaturate(android.graphics.Color.rgb(128, 126, 124), lightTheme = false)

        val hsl = result.hsl
        assertEquals(0.016f, hsl.saturation, 0.01f)
        assertEquals(0.494f, hsl.lightness, 0.01f)
    }

    @Test
    fun `m3eSaturate forces lightness to at least 0_5 in light theme`() {
        // rgb(20, 60, 120) -> HSL(216, ~0.714, ~0.275); light theme -> S unchanged, L raised to 0.5
        val result = m3eSaturate(android.graphics.Color.rgb(20, 60, 120), lightTheme = true)

        val hsl = result.hsl
        assertEquals(216f, hsl.hue, 5f)
        assertEquals(0.714f, hsl.saturation, 0.01f)
        assertEquals(0.5f, hsl.lightness, 0.01f)
    }

    @Test
    fun `m3eDarkenBy halves RGB in dark theme and keeps the color in light theme`() {
        val input = Color(0.8f, 0.4f, 0.2f, 1f)

        val dark = input.m3eDarkenBy(lightTheme = false)
        // Compose Color stores 8-bit components, so quantization drifts up to 1/255 (~0.004)
        // from the ideal float values (e.g. 0.2f * 0.5f -> 26/255).
        assertEquals(0.4f, dark.red, 0.01f)
        assertEquals(0.2f, dark.green, 0.01f)
        assertEquals(0.1f, dark.blue, 0.01f)
        assertEquals(1f, dark.alpha, 0.001f)

        val light = input.m3eDarkenBy(lightTheme = true)
        assertEquals(input, light)
    }

    @Test
    fun `a two-region cover uses the dominant swatch for its palette`() = runBlocking {
        for (isDark in listOf(true, false)) {
            val bitmap = twoRegionBitmap()
            val swatchPalette = Palette.from(bitmap).maximumColorCount(8).generate()
            val dominant = swatchPalette.getDominantColor(0)
            val vibrant = swatchPalette.getVibrantColor(0)
            val dominantHsl = FloatArray(3)
            colorToHSL(dominant, dominantHsl)
            val vibrantHsl = FloatArray(3)
            colorToHSL(vibrant, vibrantHsl)

            val reference = dynamicColorPaletteOf(dominantHsl, isDark)
            val vibrantBased = dynamicColorPaletteOf(vibrantHsl, isDark)
            val result = SharedArtworkColors.fromBitmap(bitmap)?.display(isDark, keepDark = false)?.palette

            assertNotNull(result)
            assertNotEquals(
                "fixture must distinguish the dominant and vibrant hues (isDark=$isDark)",
                reference,
                vibrantBased,
            )
            assertEquals(
                "the shared palette must use the dominant hue (isDark=$isDark)",
                reference,
                result,
            )
        }
    }

    @Test
    fun `low-saturation dominant is rescued to the most saturated swatch`() = runBlocking {
        val bitmap = twoRegionBitmap(
            android.graphics.Color.rgb(150, 148, 146),
            android.graphics.Color.rgb(200, 30, 30),
        )
        for (isDark in listOf(true, false)) {
            val swatchPalette = Palette.from(bitmap).maximumColorCount(8).generate()
            val dominant = swatchPalette.getDominantColor(0)
            val dominantHsl = FloatArray(3)
            colorToHSL(dominant, dominantHsl)
            // Fixture premises: the dominant is below the rescue threshold while the cover is
            // not achromatic (the red region keeps the max channel spread above the threshold).
            assertTrue("fixture premise: dominant S < 0.08 (isDark=$isDark)", dominantHsl[1] < 0.08f)
            assertTrue(
                "fixture premise: cover is not achromatic (isDark=$isDark)",
                swatchPalette.swatches.maxOf { channelDelta(it.rgb) } >= ACHROMATIC_CHANNEL_DELTA_THRESHOLD,
            )

            val saturated = requireNotNull(swatchPalette.swatches.maxByOrNull { it.hsl[1] })
            val reference = dynamicColorPaletteOf(saturated.hsl, isDark)
            val noRescueDominantBased = dynamicColorPaletteOf(dominantHsl, isDark)
            val result = SharedArtworkColors.fromBitmap(bitmap)?.display(isDark, keepDark = false)?.palette

            assertNotNull(result)
            assertNotEquals(
                "the rescue must change the result versus the no-rescue dominant palette (isDark=$isDark)",
                noRescueDominantBased,
                result,
            )
            assertEquals("the rescue must use the saturated swatch (isDark=$isDark)", reference, result)
            val accentHue = checkNotNull(result).accent.hsl
            assertEquals("the rescue must pick the red swatch's hue (isDark=$isDark)", 0f, accentHue.hue, 5f)
        }
    }

    @Test
    fun `m3eCoverBackgroundColor renders the dominant swatch, not the vibrant one`() = runBlocking {
        val bitmap = twoRegionBitmap()
        val colors = SharedArtworkColors.fromBitmap(bitmap)?.display(isDark = false, keepDark = false)?.colors
        assertNotNull("expected swatches for a two-region bitmap", colors)

        val vibrant = checkNotNull(colors).vibrant
        val dominant = colors.dominant
        assertNotEquals(
            "fixture must yield distinct dominant/vibrant swatches",
            m3eSaturate(dominant, lightTheme = false),
            m3eSaturate(vibrant, lightTheme = false),
        )

        assertEquals(
            m3eSaturate(dominant, lightTheme = false).m3eDarkenBy(lightTheme = false),
            m3eCoverBackgroundColor(dominant, lightTheme = false),
        )
        assertNotEquals(
            m3eSaturate(vibrant, lightTheme = false).m3eDarkenBy(lightTheme = false),
            m3eCoverBackgroundColor(dominant, lightTheme = false),
        )
    }

    @Test
    fun `m3eCoverForegroundArgb uses the dominant swatch, not the vibrant one`() = runBlocking {
        val bitmap = twoRegionBitmap()
        val colors = SharedArtworkColors.fromBitmap(bitmap)?.display(isDark = false, keepDark = false)?.colors
        assertNotNull("expected swatches for a two-region bitmap", colors)

        val vibrant = checkNotNull(colors).vibrant
        val dominant = colors.dominant
        assertNotEquals(
            "fixture must yield distinct dominant/vibrant swatches",
            m3eSaturate(dominant, lightTheme = false).toArgb(),
            m3eSaturate(vibrant, lightTheme = false).toArgb(),
        )

        assertEquals(
            m3eSaturate(dominant, lightTheme = false).toArgb(),
            m3eCoverForegroundArgb(dominant, lightTheme = false),
        )
        assertNotEquals(
            m3eSaturate(vibrant, lightTheme = false).toArgb(),
            m3eCoverForegroundArgb(dominant, lightTheme = false),
        )
    }
}
