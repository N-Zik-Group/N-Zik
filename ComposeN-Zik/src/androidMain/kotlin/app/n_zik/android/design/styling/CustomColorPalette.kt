package app.n_zik.android.design.styling

import android.content.Context
import androidx.compose.ui.graphics.Color
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.customThemeDark_Background0Key
import app.n_zik.android.data.settings.customThemeDark_Background1Key
import app.n_zik.android.data.settings.customThemeDark_Background2Key
import app.n_zik.android.data.settings.customThemeDark_Background3Key
import app.n_zik.android.data.settings.customThemeDark_Background4Key
import app.n_zik.android.data.settings.customThemeDark_TextKey
import app.n_zik.android.data.settings.customThemeDark_accentKey
import app.n_zik.android.data.settings.customThemeDark_iconButtonPlayerKey
import app.n_zik.android.data.settings.customThemeDark_textDisabledKey
import app.n_zik.android.data.settings.customThemeDark_textSecondaryKey
import app.n_zik.android.data.settings.customThemeLight_Background0Key
import app.n_zik.android.data.settings.customThemeLight_Background1Key
import app.n_zik.android.data.settings.customThemeLight_Background2Key
import app.n_zik.android.data.settings.customThemeLight_Background3Key
import app.n_zik.android.data.settings.customThemeLight_Background4Key
import app.n_zik.android.data.settings.customThemeLight_TextKey
import app.n_zik.android.data.settings.customThemeLight_accentKey
import app.n_zik.android.data.settings.customThemeLight_iconButtonPlayerKey
import app.n_zik.android.data.settings.customThemeLight_textDisabledKey
import app.n_zik.android.data.settings.customThemeLight_textSecondaryKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.theme.options.ColorPaletteMode


fun customColorPalette(colorPalette: ColorPalette, context: Context, isSystemInDarkTheme: Boolean): ColorPalette {
    val preferences = context.preferences
    return customColorPalette(colorPalette, preferences.getEnum(colorPaletteModeKey, ColorPaletteMode.Dark),
        isSystemInDarkTheme, preferences::getInt)
}

internal fun customColorPalette(
    colorPalette: ColorPalette,
    colorPaletteMode: ColorPaletteMode,
    isSystemInDarkTheme: Boolean,
    readColor: (String, Int) -> Int,
): ColorPalette {

    val customThemeLight = colorPalette.copy(
        background0 = Color(readColor(customThemeLight_Background0Key, DefaultLightColorPalette.background0.hashCode())),
        background1 = Color(readColor(customThemeLight_Background1Key, DefaultLightColorPalette.background1.hashCode())),
        background2 = Color(readColor(customThemeLight_Background2Key, DefaultLightColorPalette.background2.hashCode())),
        background3 = Color(readColor(customThemeLight_Background3Key, DefaultLightColorPalette.background3.hashCode())),
        background4 = Color(readColor(customThemeLight_Background4Key, DefaultLightColorPalette.background4.hashCode())),
        text = Color(readColor(customThemeLight_TextKey, DefaultLightColorPalette.text.hashCode())),
        textSecondary = Color(readColor(customThemeLight_textSecondaryKey, DefaultLightColorPalette.textSecondary.hashCode())),
        textDisabled = Color(readColor(customThemeLight_textDisabledKey, DefaultLightColorPalette.textDisabled.hashCode())),
        iconButtonPlayer = Color(readColor(customThemeLight_iconButtonPlayerKey, DefaultLightColorPalette.iconButtonPlayer.hashCode())),
        accent = Color(readColor(customThemeLight_accentKey, DefaultLightColorPalette.accent.hashCode()))
    )

    val customThemeDark = colorPalette.copy(
        background0 = Color(readColor(customThemeDark_Background0Key, DefaultDarkColorPalette.background0.hashCode())),
        background1 = Color(readColor(customThemeDark_Background1Key, DefaultDarkColorPalette.background1.hashCode())),
        background2 = Color(readColor(customThemeDark_Background2Key, DefaultDarkColorPalette.background2.hashCode())),
        background3 = Color(readColor(customThemeDark_Background3Key, DefaultDarkColorPalette.background3.hashCode())),
        background4 = Color(readColor(customThemeDark_Background4Key, DefaultDarkColorPalette.background4.hashCode())),
        text = Color(readColor(customThemeDark_TextKey, DefaultDarkColorPalette.text.hashCode())),
        textSecondary = Color(readColor(customThemeDark_textSecondaryKey, DefaultDarkColorPalette.textSecondary.hashCode())),
        textDisabled = Color(readColor(customThemeDark_textDisabledKey, DefaultDarkColorPalette.textDisabled.hashCode())),
        iconButtonPlayer = Color(readColor(customThemeDark_iconButtonPlayerKey, DefaultDarkColorPalette.iconButtonPlayer.hashCode())),
        accent = Color(readColor(customThemeDark_accentKey, DefaultDarkColorPalette.accent.hashCode()))
    )

    return when (colorPaletteMode) {
        ColorPaletteMode.Dark, ColorPaletteMode.PitchBlack, ColorPaletteMode.PureBlack -> customThemeDark
        ColorPaletteMode.Light -> customThemeLight
        ColorPaletteMode.System -> when (isSystemInDarkTheme) {
            true -> customThemeDark
            false -> customThemeLight
        }
    }
}
