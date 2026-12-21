package app.n_zik.android.design.theme

import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.feature.player.components.artwork.m3eRecapRestoredDynamicPalette

/** Restore playback colors only for Dynamic; persisted preferences own the other themes. */
internal fun startupAppearance(
    restored: Appearance,
    configured: Appearance,
    paletteName: ColorPaletteName,
    paletteMode: ColorPaletteMode,
    systemIsDark: Boolean,
    respectThemeBrightness: Boolean = DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT,
): Appearance {
    if (paletteName != ColorPaletteName.Dynamic) return configured.forPaletteMode(paletteMode)

    val themeIsDark = paletteMode == ColorPaletteMode.Dark ||
        (paletteMode == ColorPaletteMode.PitchBlack || paletteMode == ColorPaletteMode.PureBlack) ||
        (paletteMode == ColorPaletteMode.System && systemIsDark)
    val palette = restored.colorPalette.m3eRecapRestoredDynamicPalette(paletteName, themeIsDark)
        .keepMonochromeColorsDark(respectThemeBrightness)
    return configured.copy(
        colorPalette = palette,
        typography = configured.typography.withColor(palette.text),
    ).forPaletteMode(paletteMode)
}
