package app.n_zik.android.integration.widgets.appearance

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import app.n_zik.android.feature.player.components.artwork.ArtworkColorSnapshot
import app.n_zik.android.feature.player.components.artwork.SharedArtworkColors
import app.n_zik.android.design.theme.DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.applyPitchBlack
import app.n_zik.android.design.styling.colorPaletteOf

/** Resolves complete cover roles for the active profile; never reads the old partial widget cache. */
internal suspend fun loadWidgetArtworkColors(context: Context, uri: String?, bitmap: Bitmap?): ArtworkColorSnapshot? =
    // BitmapProvider can still expose the preceding cover while a new URI is loading.
    // Only URI-less callers can prove that their bitmap is the authoritative source.
    SharedArtworkColors.load(context, uri, bitmap = bitmap.takeIf { uri.isNullOrBlank() })

internal fun widgetArtworkPalette(context: Context, snapshot: ArtworkColorSnapshot?): ColorPalette {
    val preferences = context.preferences
    val systemDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val mode = preferences.getEnum(colorPaletteModeKey, ColorPaletteMode.Dark)
    val dark = mode == ColorPaletteMode.Dark || (mode == ColorPaletteMode.PitchBlack || mode == ColorPaletteMode.PureBlack) || mode == ColorPaletteMode.System && systemDark
    val keepDark = preferences.getBoolean(dynamicThemeRespectBrightnessKey, DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT)
    val palette = snapshot?.display(dark, keepDark)?.palette
        ?: colorPaletteOf(ColorPaletteName.Dynamic, mode, systemDark)
    return if (mode == ColorPaletteMode.PitchBlack || mode == ColorPaletteMode.PureBlack) palette.applyPitchBlack else palette
}
