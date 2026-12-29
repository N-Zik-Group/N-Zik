package app.n_zik.android.feature.player.components.artwork

import kotlin.math.roundToInt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import kotlinx.coroutines.withContext

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.dynamicColorPaletteOf

/** Neither cached colors nor display roles retain artwork pixels. */
data class ArtworkColorSnapshot internal constructor(
    val lightPalette: ColorPalette?,
    val darkPalette: ColorPalette?,
    val lightColors: M3ECoverColors?,
    val darkColors: M3ECoverColors?,
    val fallbackDominant: Color?,
    val isMonochrome: Boolean,
    internal val artworkSamples: List<Color> = emptyList(),
) {
    /** Selects display colors without retaining or quantizing the artwork again. */
    fun display(isDark: Boolean, keepDark: Boolean): ArtworkDisplayColors {
        val originalPalette = if (isDark) darkPalette else lightPalette
        val originalColors = if (isDark) darkColors else lightColors
        val source = originalColors?.dominant?.let(::Color) ?: fallbackDominant
        val forceDark = keepDark && isMonochrome && source != null
        val isExtremeBlack = fallbackDominant == Color.Black && artworkSamples.all { it == Color.Black }
        val neutral = forceDark || isExtremeBlack
        val palette = if (neutral) {
            dynamicColorPaletteOf(source ?: Color.Gray, isDark || forceDark)
        } else originalPalette
        val background = background(isExtremeBlack, forceDark, palette, originalColors, isDark, source)
        val foreground = foreground(isExtremeBlack, forceDark, palette, originalColors, isDark, source)
        val colors = displayCoverColors(originalColors, background, neutral)
        return ArtworkDisplayColors(palette, colors, if (forceDark) background else source,
            background, foreground, forceDark, isMonochrome, artworkSamples, isExtremeBlack)
    }

    private fun displayCoverColors(
        original: M3ECoverColors?,
        background: Color?,
        neutral: Boolean,
    ): M3ECoverColors? {
        if (!neutral || background == null) return original
        val value = background.toArgb()
        return M3ECoverColors(value, value, value, value, value, value, value)
    }

    private fun background(
        isExtremeBlack: Boolean, forceDark: Boolean, palette: ColorPalette?,
        originalColors: M3ECoverColors?, isDark: Boolean, source: Color?,
    ): Color? = when {
        isExtremeBlack -> Color.Black
        forceDark -> palette?.background1
        else -> originalColors?.let { m3eCoverBackgroundColor(it.dominant, !isDark) } ?: source
    }

    private fun foreground(
        isExtremeBlack: Boolean, forceDark: Boolean, palette: ColorPalette?,
        originalColors: M3ECoverColors?, isDark: Boolean, source: Color?,
    ): Color? = when {
        isExtremeBlack -> Color.White
        forceDark -> palette?.text
        else -> originalColors?.let { Color(m3eCoverForegroundArgb(it.dominant, !isDark)) } ?: source
    }
}

/** Display roles for the requested brightness and monochrome policy. */
data class ArtworkDisplayColors(
    val palette: ColorPalette?,
    val colors: M3ECoverColors?,
    val dominant: Color?,
    val background: Color?,
    val foreground: Color?,
    val forceDark: Boolean,
    val isMonochrome: Boolean,
    internal val artworkSamples: List<Color> = emptyList(),
    internal val isExtremeBlack: Boolean = false,
)

/** One normal quantization; the existing pure-white/black recovery is shared too. */
internal suspend fun analyzeArtworkColors(
    bitmap: Bitmap,
    quantize: (Bitmap, Boolean) -> Palette = { image, unfiltered ->
        Palette.from(image).maximumColorCount(8).apply { if (unfiltered) clearFilters() }.generate()
    },
): ArtworkColorSnapshot = withContext(NzikDispatchers.MEDIA) {
    val input = artworkPaletteBitmap(bitmap)
    try {
        val swatches = quantize(input, false)
        val light = coverPaletteFromSwatches(swatches, false)
        val dark = coverPaletteFromSwatches(swatches, true)
        val fallback = if (light == null) quantize(input, true) else null
        val sourceSwatches = fallback?.swatches ?: swatches.swatches
        val monochrome = sourceSwatches.isNotEmpty() && sourceSwatches.all {
            channelDelta(it.rgb) < ACHROMATIC_CHANNEL_DELTA_THRESHOLD
        }
        val dominant = (fallback ?: swatches).dominantSwatch
        val samples = (listOfNotNull(dominant) + sourceSwatches).distinctBy { it.rgb }.map { Color(it.rgb) }
        ArtworkColorSnapshot(light?.palette, dark?.palette, light?.colors, dark?.colors,
            fallback?.dominantSwatch?.rgb?.let(::Color), monochrome, samples)
    } finally {
        if (input !== bitmap) input.recycle()
    }
}

/** Palette resizes via createScaledBitmap, which requires a color space on recent Android. */
private fun artworkPaletteBitmap(bitmap: Bitmap): Bitmap {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || bitmap.colorSpace != null) return bitmap
    val maxDimension = 128f
    val scale = (maxDimension / maxOf(bitmap.width, bitmap.height)).coerceAtMost(1f)
    val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
    val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        Canvas(output).drawBitmap(bitmap, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
    } catch (failure: RuntimeException) {
        output.recycle()
        throw failure
    }
    return output
}
