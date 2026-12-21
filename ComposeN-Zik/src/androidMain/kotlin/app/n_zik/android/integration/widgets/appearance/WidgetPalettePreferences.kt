package app.n_zik.android.integration.widgets.appearance

import android.content.SharedPreferences
import androidx.compose.ui.graphics.toArgb
import app.n_zik.android.design.styling.ColorPalette

internal fun saveWidgetPalette(preferences: SharedPreferences, palette: ColorPalette) {
    preferences.edit()
        .putInt("widget_palette_accent", palette.accent.toArgb())
        .putInt("widget_palette_background1", palette.background1.toArgb())
        .putInt("widget_palette_background2", palette.background2.toArgb())
        .putInt("widget_palette_text", palette.text.toArgb())
        .putInt("widget_palette_textSecondary", palette.textSecondary.toArgb())
        .putBoolean("widget_palette_isDark", palette.isDark)
        .putLong("widget_palette_timestamp", System.currentTimeMillis())
        .apply()
}
