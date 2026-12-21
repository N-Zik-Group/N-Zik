package app.n_zik.android.design.theme

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.dynamicColorPaletteOf
import app.n_zik.android.feature.player.components.artwork.channelDelta

internal const val dynamicThemeRespectBrightnessKey = "dynamicThemeRespectBrightness"
internal const val DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT = false

internal fun dynamicArtworkFallback(isDark: Boolean): ColorPalette =
    dynamicColorPaletteOf(Color(0xFF8B5CF6), isDark)

/** Keeps monochrome dynamic palettes dark with matching foregrounds in every theme mode. */
internal fun ColorPalette.keepMonochromeColorsDark(
    enabled: Boolean,
): ColorPalette {
    // Neutral cover extraction zeros saturation; faintly colored accents must keep their palette.
    if (!enabled || channelDelta(accent.toArgb()) != 0f) return this
    return dynamicColorPaletteOf(accent, true)
}
