package app.n_zik.android.feature.player.components.artwork

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import org.robolectric.annotation.Config

internal abstract class CoverPaletteExtractorTestBase {
    protected fun solidBitmap(color: Int, size: Int = 16): Bitmap {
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

    /** 70% rgb(150, 110, 170) (dominant region) + 30% rgb(100, 30, 200) (vibrant region). */
    protected fun twoRegionBitmap(): Bitmap =
        twoRegionBitmap(android.graphics.Color.rgb(150, 110, 170), android.graphics.Color.rgb(100, 30, 200))

    /** Independent HSL -> RGB reference used to compute expected colors in the tests above. */
    protected fun hslToRgb(hue: Float, saturation: Float, lightness: Float, darken: Float): Color {
        val s = saturation.coerceIn(0f, 1f)
        val l = lightness.coerceIn(0f, 1f)
        val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
        val x = c * (1f - kotlin.math.abs(((hue / 60f) % 2f) - 1f))
        val m = l - c / 2f
        val (r, g, b) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color((r + m) * darken, (g + m) * darken, (b + m) * darken)
    }
}
