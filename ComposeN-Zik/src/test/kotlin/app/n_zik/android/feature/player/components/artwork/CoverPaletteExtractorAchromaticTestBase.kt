package app.n_zik.android.feature.player.components.artwork

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils.colorToHSL
import androidx.palette.graphics.Palette
import org.robolectric.annotation.Config

import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.dynamicColorPaletteOf

internal abstract class CoverPaletteExtractorAchromaticTestBase {
    protected fun solidBitmap(color: Int, size: Int = 32): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size) { color }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        return bitmap
    }

    protected fun twoRegionBitmap(first: Int, second: Int, firstRatio: Int = 70, size: Int = 32): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size) { index ->
            if (index < (size * size * firstRatio) / 100) first else second
        }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        return bitmap
    }

    protected fun hslOf(rgb: Int): FloatArray {
        val hsl = FloatArray(3)
        colorToHSL(rgb, hsl)
        return hsl
    }

    protected fun M3ECoverColors.swatches(): List<Int> =
        listOf(dominant, vibrant, lightVibrant, darkVibrant, muted, lightMuted, darkMuted)

    /** Expected swatches before achromatic normalization. */
    protected fun preGuardSwatches(bitmap: Bitmap, isDark: Boolean): M3ECoverColors? {
        val swatchPalette = Palette.from(bitmap).maximumColorCount(8).generate()
        val fallback = swatchFallbackAccent(swatchPalette, isDark) ?: return null
        return M3ECoverColors(
            dominant = swatchPalette.getDominantColor(fallback),
            vibrant = swatchPalette.getVibrantColor(fallback),
            lightVibrant = swatchPalette.getLightVibrantColor(fallback),
            darkVibrant = swatchPalette.getDarkVibrantColor(fallback),
            muted = swatchPalette.getMutedColor(fallback),
            lightMuted = swatchPalette.getLightMutedColor(fallback),
            darkMuted = swatchPalette.getDarkMutedColor(fallback),
        )
    }

    protected fun swatchFallbackAccent(palette: Palette, isDark: Boolean): Int? {
        val dominantHsl = palette.dominantSwatch?.hsl ?: return null
        val saturatedHsl = palette.swatches.maxByOrNull { it.hsl[1] }?.hsl
        val accentHsl = saturatedHsl?.takeIf { dominantHsl[1] < 0.08f && it[1] > 0f } ?: dominantHsl
        return dynamicColorPaletteOf(accentHsl, isDark).accent.toArgb()
    }

    protected suspend fun display(bitmap: Bitmap, isDark: Boolean): ArtworkDisplayColors =
        requireNotNull(SharedArtworkColors.fromBitmap(bitmap)).display(isDark, keepDark = false)

    protected fun ColorPalette.backgroundLightnesses(): List<Float> =
        listOf(background0, background1, background2, background3, background4)
            .map { background -> hslOf(background.toArgb())[2] }

    protected fun syntheticRamp(
        bg0: Float,
        bg1: Float,
        bg2: Float,
        bg3: Float,
        bg4: Float,
        toneIsDark: Boolean,
    ): ColorPalette {
        fun gray(lightness: Float) = Color.hsl(0f, 0f, lightness)
        return ColorPalette(
            background0 = gray(bg0),
            background1 = gray(bg1),
            background2 = gray(bg2),
            background3 = gray(bg3),
            background4 = gray(bg4),
            accent = gray(0.5f),
            onAccent = if (toneIsDark) Color.Black else Color.White,
            text = gray(if (toneIsDark) 0.88f else 0.12f),
            textSecondary = gray(if (toneIsDark) 0.65f else 0.4f),
            textDisabled = gray(if (toneIsDark) 0.4f else 0.65f),
            isDark = toneIsDark,
            iconButtonPlayer = gray(if (toneIsDark) 0.88f else 0.12f),
        )
    }
}
