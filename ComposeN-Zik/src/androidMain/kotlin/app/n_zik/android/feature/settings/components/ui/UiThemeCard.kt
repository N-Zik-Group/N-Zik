package app.n_zik.android.feature.settings.components.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.components.common.controls.CardCategoryLabel
import app.n_zik.android.feature.settings.components.common.controls.ColorSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSectionDivider
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.design.theme.DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.customColorKey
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
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.DefaultLightColorPalette

private val LightResetLabels = intArrayOf(
    R.string.settings_theme_light_colors_reset_description,
    R.string.common_color_source_theme,
    R.string.settings_theme_light_colors_reset_title,
)

private val DarkResetLabels = intArrayOf(
    R.string.settings_theme_dark_colors_reset_description,
    R.string.common_color_source_theme,
    R.string.settings_theme_dark_colors_reset_title,
)

/** Owns appearance preferences and palette confirmations. */
@Composable
internal fun UiThemeCard(search: Search) {
    val context = LocalContext.current
    val colorPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
    var colorPaletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)
    var respectThemeBrightness by rememberPreference(dynamicThemeRespectBrightnessKey, DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT)
    val customThemeLight_Background0 = rememberPreference(customThemeLight_Background0Key, DefaultLightColorPalette.background0.hashCode())
    val customThemeLight_Background1 = rememberPreference(customThemeLight_Background1Key, DefaultLightColorPalette.background1.hashCode())
    val customThemeLight_Background2 = rememberPreference(customThemeLight_Background2Key, DefaultLightColorPalette.background2.hashCode())
    val customThemeLight_Background3 = rememberPreference(customThemeLight_Background3Key, DefaultLightColorPalette.background3.hashCode())
    val customThemeLight_Background4 = rememberPreference(customThemeLight_Background4Key, DefaultLightColorPalette.background4.hashCode())
    val customThemeLight_Text = rememberPreference(customThemeLight_TextKey, DefaultLightColorPalette.text.hashCode())
    val customThemeLight_TextSecondary = rememberPreference(customThemeLight_textSecondaryKey, DefaultLightColorPalette.textSecondary.hashCode())
    val customThemeLight_TextDisabled = rememberPreference(customThemeLight_textDisabledKey, DefaultLightColorPalette.textDisabled.hashCode())
    val customThemeLight_IconButtonPlayer = rememberPreference(customThemeLight_iconButtonPlayerKey, DefaultLightColorPalette.iconButtonPlayer.hashCode())
    val customThemeLight_Accent = rememberPreference(customThemeLight_accentKey, DefaultLightColorPalette.accent.hashCode())
    val customThemeDark_Background0 = rememberPreference(customThemeDark_Background0Key, DefaultDarkColorPalette.background0.hashCode())
    val customThemeDark_Background1 = rememberPreference(customThemeDark_Background1Key, DefaultDarkColorPalette.background1.hashCode())
    val customThemeDark_Background2 = rememberPreference(customThemeDark_Background2Key, DefaultDarkColorPalette.background2.hashCode())
    val customThemeDark_Background3 = rememberPreference(customThemeDark_Background3Key, DefaultDarkColorPalette.background3.hashCode())
    val customThemeDark_Background4 = rememberPreference(customThemeDark_Background4Key, DefaultDarkColorPalette.background4.hashCode())
    val customThemeDark_Text = rememberPreference(customThemeDark_TextKey, DefaultDarkColorPalette.text.hashCode())
    val customThemeDark_TextSecondary = rememberPreference(customThemeDark_textSecondaryKey, DefaultDarkColorPalette.textSecondary.hashCode())
    val customThemeDark_TextDisabled = rememberPreference(customThemeDark_textDisabledKey, DefaultDarkColorPalette.textDisabled.hashCode())
    val customThemeDark_IconButtonPlayer = rememberPreference(customThemeDark_iconButtonPlayerKey, DefaultDarkColorPalette.iconButtonPlayer.hashCode())
    val customThemeDark_Accent = rememberPreference(customThemeDark_accentKey, DefaultDarkColorPalette.accent.hashCode())
    var customColor by rememberPreference(customColorKey, Color.Green.hashCode())
    var resetCustomLightThemeDialog by rememberSaveable { mutableStateOf(false) }
    var resetCustomDarkThemeDialog by rememberSaveable { mutableStateOf(false) }
    DialogPresence(visible = resetCustomLightThemeDialog) {
        ConfirmationDialog(
            title = stringResource(R.string.settings_theme_light_colors_reset_title),
            confirmText = stringResource(R.string.common_action_reset),
            text = stringResource(R.string.settings_theme_light_colors_reset_confirmation),
            onDismiss = { resetCustomLightThemeDialog = false },
            onConfirm = {
                resetCustomLightThemeDialog = false
                resetUiPalette(context, dark = false)
            }
        )
    }

    DialogPresence(visible = resetCustomDarkThemeDialog) {
        ConfirmationDialog(
            title = stringResource(R.string.settings_theme_dark_colors_reset_title),
            confirmText = stringResource(R.string.common_action_reset),
            text = stringResource(R.string.settings_theme_dark_colors_reset_confirmation),
            onDismiss = { resetCustomDarkThemeDialog = false },
            onConfirm = {
                resetCustomDarkThemeDialog = false
                resetUiPalette(context, dark = true)
            }
        )
    }

    val brightnessTitle = stringResource(R.string.settings_theme_keep_dark_mode_label)
    val brightnessDescription = stringResource(R.string.settings_theme_keep_dark_mode_description)
    val brightnessSearchMatch = search.inputValue.isBlank() ||
        brightnessTitle.contains(search.inputValue, true) ||
        brightnessDescription.contains(search.inputValue, true) ||
        stringResource(R.string.common_color_source_theme).contains(search.inputValue, true)
    val themeModeEnabled = !colorPaletteName.isAlwaysDark
    val uiSearchContextMatch = search.matchesSetting(R.string.common_color_source_theme) ||
        (themeModeEnabled && stringResource(R.string.settings_theme_mode_label).contains(search.inputValue, true)) ||
        (colorPaletteName == ColorPaletteName.Dynamic && brightnessSearchMatch)

    AnimatedVisibility(
        visible = uiSearchContextMatch,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("ui.card.theme"),
            title = stringResource(R.string.common_color_source_theme),
            icon = R.drawable.color_palette,
            content = {
                var showThemeDialog by remember { mutableStateOf(false) }
                var pendingPalette by remember { mutableStateOf<ColorPaletteName?>(null) }
                if (search.matchesSetting(R.string.common_color_source_theme)) {
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("ui.theme.theme"),
                        title = stringResource(R.string.common_color_source_theme),
                        text = stringResource(R.string.theme_palette_description),
                        selectedValueText = colorPaletteName.text,
                        icon = R.drawable.color_palette,
                        onClick = { showThemeDialog = true }
                    )
                }

                DialogPresence(
                    visible = showThemeDialog,
                    onHidden = {
                        pendingPalette?.let { palette ->
                            context.preferences.edit {
                                putEnum(colorPaletteNameKey, palette)
                                if (palette.isAlwaysDark) putEnum(colorPaletteModeKey, ColorPaletteMode.Dark)
                                else if (colorPaletteName.isAlwaysDark) putEnum(colorPaletteModeKey, ColorPaletteMode.System)
                            }
                        }
                        pendingPalette = null
                    },
                ) {
                    ValueSelectorDialog(
                        title = stringResource(R.string.common_color_source_theme),
                        selectedValue = colorPaletteName,
                        onValueSelected = { pendingPalette = it },
                        valueText = { it.text },
                        values = ColorPaletteName.values().toList(),
                        onDismiss = { showThemeDialog = false }
                    )
                }

                var showThemeModeDialog by remember { mutableStateOf(false) }
                SettingsEntryVisibility(
                    visible = themeModeEnabled && search.matchesSetting(R.string.settings_theme_mode_label),
                ) {
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("ui.theme.theme_mode"),
                        title = stringResource(R.string.settings_theme_mode_label),
                        text = stringResource(R.string.theme_mode_description),
                        selectedValueText = colorPaletteMode.text,
                        icon = R.drawable.sparkles,
                        onClick = { showThemeModeDialog = true }
                    )
                }

                DialogPresence(visible = themeModeEnabled && showThemeModeDialog) {
                    ValueSelectorDialog(
                        title = stringResource(R.string.settings_theme_mode_label),
                        selectedValue = colorPaletteMode,
                        onValueSelected = { colorPaletteMode = it },
                        valueText = { it.text },
                        values = ColorPaletteMode.values().toList(),
                        onDismiss = { showThemeModeDialog = false }
                    )
                }

                SettingsEntryVisibility(
                    visible = colorPaletteName == ColorPaletteName.Dynamic && brightnessSearchMatch,
                ) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("ui.theme.respect_brightness"),
                        title = brightnessTitle,
                        text = brightnessDescription,
                        isChecked = respectThemeBrightness,
                        onCheckedChange = { respectThemeBrightness = it },
                        icon = R.drawable.theme_brightness,
                    )
                }

                SettingsEntryVisibility(visible = colorPaletteName == ColorPaletteName.CustomColor) {
                    Column {
                        if (search.matchesSetting(
                            R.string.settings_theme_custom_colors_label,
                            R.string.common_color_source_theme,
                        )) {
                            ColorSettingEntry(
                                title = stringResource(R.string.settings_theme_custom_colors_label),
                                text = stringResource(R.string.theme_custom_accent_description),
                                color = Color(customColor),
                                onColorSelected = { customColor = it.hashCode() },
                                modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("ui.theme.customcolor")
                            )
                        }
                    }
                }

                SettingsEntryVisibility(visible = colorPaletteName == ColorPaletteName.Customized) {
                    Column(modifier = Modifier.padding(start = 25.dp)) {

                        if (search.inputValue.isBlank()) {
                            CardCategoryLabel(stringResource(R.string.settings_theme_light_mode_label))
                        }

                        val lightPaletteMatches = search.matchesSetting(
                            R.string.settings_theme_light_mode_label,
                            R.string.common_color_source_theme,
                        )
                        PaletteColorSetting(
                            search, lightPaletteMatches, "ui.theme.color_background_1",
                            R.string.settings_theme_background_1_color_label,
                            R.string.theme_light_palette_background_1_description, customThemeLight_Background0,
                        )
                        PaletteColorSetting(
                            search, lightPaletteMatches, "ui.theme.color_background_2",
                            R.string.settings_theme_background_2_color_label,
                            R.string.theme_light_palette_background_2_description, customThemeLight_Background1,
                        )
                        PaletteColorSetting(
                            search, lightPaletteMatches, "ui.theme.color_background_3",
                            R.string.settings_theme_background_3_color_label,
                            R.string.theme_light_palette_background_3_description, customThemeLight_Background2,
                        )
                        PaletteColorSetting(
                            search, lightPaletteMatches, "ui.theme.color_background_4",
                            R.string.settings_theme_background_4_color_label,
                            R.string.theme_light_palette_background_4_description, customThemeLight_Background3,
                        )
                        PaletteColorSetting(
                            search, lightPaletteMatches, "ui.theme.color_background_5",
                            R.string.settings_theme_background_5_color_label,
                            R.string.theme_light_palette_background_5_description, customThemeLight_Background4,
                        )
                        PaletteColorSetting(
                            search, lightPaletteMatches, "ui.theme.color_text",
                            R.string.settings_theme_primary_text_color_label,
                            R.string.theme_light_palette_text_description, customThemeLight_Text,
                        )
                        PaletteColorSetting(
                            search, lightPaletteMatches, "ui.theme.color_text_secondary",
                            R.string.settings_theme_secondary_text_color_label,
                            R.string.theme_light_palette_text_secondary_description, customThemeLight_TextSecondary,
                        )
                        PaletteColorSetting(
                            search, lightPaletteMatches, "ui.theme.color_text_disabled",
                            R.string.settings_theme_disabled_text_color_label,
                            R.string.theme_light_palette_text_disabled_description, customThemeLight_TextDisabled,
                        )
                        PaletteColorSetting(
                            search, lightPaletteMatches, "ui.theme.color_icon_button_player",
                            R.string.settings_theme_player_button_icon_color_label,
                            R.string.theme_light_palette_icon_button_player_description, customThemeLight_IconButtonPlayer,
                        )
                        PaletteColorSetting(
                            search, lightPaletteMatches, "ui.theme.color_accent",
                            R.string.settings_theme_accent_color_label,
                            R.string.theme_light_palette_accent_description, customThemeLight_Accent,
                        )


                        if (search.matchesSetting(LightResetLabels)) {
                            OtherSettingsEntry(
                                modifier = Modifier.settingsSearchTarget("ui.theme.title_reset_customized_light_colors"),
                                title = stringResource(R.string.settings_theme_light_colors_reset_title),
                                text = stringResource(R.string.settings_theme_light_colors_reset_description),
                                icon = R.drawable.trash,
                                onClick = { resetCustomLightThemeDialog = true }
                            )
                        }

                        if (search.inputValue.isBlank()) {
                            SettingsCardSectionDivider()
                            CardCategoryLabel(stringResource(R.string.settings_theme_dark_mode_label))
                        }

                        val darkPaletteMatches = search.matchesSetting(
                            R.string.settings_theme_dark_mode_label, R.string.common_color_source_theme,
                        )
                        PaletteColorSetting(
                            search, darkPaletteMatches, "ui.theme.color_background_1.dark",
                            R.string.settings_theme_background_1_color_label,
                            R.string.theme_dark_palette_background_1_description, customThemeDark_Background0,
                        )
                        PaletteColorSetting(
                            search, darkPaletteMatches, "ui.theme.color_background_2.dark",
                            R.string.settings_theme_background_2_color_label,
                            R.string.theme_dark_palette_background_2_description, customThemeDark_Background1,
                        )
                        PaletteColorSetting(
                            search, darkPaletteMatches, "ui.theme.color_background_3.dark",
                            R.string.settings_theme_background_3_color_label,
                            R.string.theme_dark_palette_background_3_description, customThemeDark_Background2,
                        )
                        PaletteColorSetting(
                            search, darkPaletteMatches, "ui.theme.color_background_4.dark",
                            R.string.settings_theme_background_4_color_label,
                            R.string.theme_dark_palette_background_4_description, customThemeDark_Background3,
                        )
                        PaletteColorSetting(
                            search, darkPaletteMatches, "ui.theme.color_background_5.dark",
                            R.string.settings_theme_background_5_color_label,
                            R.string.theme_dark_palette_background_5_description, customThemeDark_Background4,
                        )
                        PaletteColorSetting(
                            search, darkPaletteMatches, "ui.theme.color_text.dark",
                            R.string.settings_theme_primary_text_color_label,
                            R.string.theme_dark_palette_text_description, customThemeDark_Text,
                        )
                        PaletteColorSetting(
                            search, darkPaletteMatches, "ui.theme.color_text_secondary.dark",
                            R.string.settings_theme_secondary_text_color_label,
                            R.string.theme_dark_palette_text_secondary_description, customThemeDark_TextSecondary,
                        )
                        PaletteColorSetting(
                            search, darkPaletteMatches, "ui.theme.color_text_disabled.dark",
                            R.string.settings_theme_disabled_text_color_label,
                            R.string.theme_dark_palette_text_disabled_description, customThemeDark_TextDisabled,
                        )
                        PaletteColorSetting(
                            search, darkPaletteMatches, "ui.theme.color_icon_button_player.dark",
                            R.string.settings_theme_player_button_icon_color_label,
                            R.string.theme_dark_palette_icon_button_player_description, customThemeDark_IconButtonPlayer,
                        )
                        PaletteColorSetting(
                            search, darkPaletteMatches, "ui.theme.color_accent.dark",
                            R.string.settings_theme_accent_color_label,
                            R.string.theme_dark_palette_accent_description, customThemeDark_Accent,
                        )
                        if (search.matchesSetting(DarkResetLabels)) {
                            OtherSettingsEntry(
                                modifier = Modifier.settingsSearchTarget("ui.theme.title_reset_customized_dark_colors"),
                                title = stringResource(R.string.settings_theme_dark_colors_reset_title),
                                text = stringResource(R.string.settings_theme_dark_colors_reset_description),
                                icon = R.drawable.trash,
                                onClick = { resetCustomDarkThemeDialog = true }
                            )
                        }

                    }
                }
            }
        )
    }
}

@Composable
private fun PaletteColorSetting(
    search: Search,
    matchesPalette: Boolean,
    target: String,
    @StringRes label: Int,
    @StringRes description: Int,
    color: MutableState<Int>,
) {
    val title = stringResource(label)
    if (!matchesPalette && !title.contains(search.inputValue, ignoreCase = true)) return
    ColorSettingEntry(
        modifier = Modifier.settingsSearchTarget(target),
        title = title,
        text = stringResource(description),
        color = Color(color.value),
        onColorSelected = { color.value = it.hashCode() },
    )
}
