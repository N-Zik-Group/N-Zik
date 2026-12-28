package app.n_zik.android.integration.widgets.appearance

import androidx.compose.ui.graphics.Color
import app.n_zik.android.design.styling.ColorPalette

internal fun widgetMeanBrightness(argb: Int): Float {
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return (r + g + b) / 3f / 255f
}

/** A synthetic gray ramp pinned per-field, so the ARGB helpers can be asserted on tone. */
internal fun syntheticWidgetPalette(toneIsDark: Boolean): ColorPalette {
    fun tone(dark: Float, light: Float) = if (toneIsDark) dark else light
    fun gray(lightness: Float) = Color.hsl(0f, 0f, lightness)
    return ColorPalette(
        background0 = gray(tone(0.1f, 0.925f)),
        background1 = gray(tone(0.15f, 0.9f)),
        background2 = gray(tone(0.2f, 0.85f)),
        background3 = gray(tone(0.3f, 0.955f)),
        background4 = gray(tone(0.2f, 0.955f)),
        accent = gray(0.5f),
        onAccent = if (toneIsDark) Color.White else Color.Black,
        text = gray(tone(0.88f, 0.12f)),
        textSecondary = gray(tone(0.65f, 0.4f)),
        textDisabled = gray(tone(0.4f, 0.65f)),
        isDark = toneIsDark,
        iconButtonPlayer = gray(tone(0.88f, 0.12f)),
    )
}
