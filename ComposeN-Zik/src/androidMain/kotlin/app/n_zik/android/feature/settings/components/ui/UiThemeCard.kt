package app.n_zik.android.feature.settings.components.ui

import android.content.Context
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
import app.n_zik.android.app.navigation.tabs.controls.Search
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
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.DefaultLightColorPalette
import app.n_zik.android.design.theme.DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.settings.components.common.controls.CardCategoryLabel
import app.n_zik.android.feature.settings.components.common.controls.ColorSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSectionDivider
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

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
    val colorPaletteNameState = rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
    val colorPaletteModeState = rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)
    val respectThemeBrightnessState = rememberPreference(dynamicThemeRespectBrightnessKey, DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT)
    val lightPalette = rememberLightPalette()
    val darkPalette = rememberDarkPalette()
    val customColorState = rememberPreference(customColorKey, Color.Green.hashCode())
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
    val colorPaletteName by colorPaletteNameState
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
                PaletteSelectionEntry(search, context, colorPaletteNameState)

                PaletteModeEntry(search, themeModeEnabled, colorPaletteModeState)

                PaletteColorSourceEntries(
                    search = search,
                    brightnessSearchMatch = brightnessSearchMatch,
                    brightnessTitle = brightnessTitle,
                    brightnessDescription = brightnessDescription,
                    colorPaletteNameState = colorPaletteNameState,
                    respectThemeBrightnessState = respectThemeBrightnessState,
                    customColorState = customColorState,
                )

                SettingsEntryVisibility(visible = colorPaletteName == ColorPaletteName.Customized) {
                    Column(modifier = Modifier.padding(start = 25.dp)) {

                        LightPaletteEntries(search, lightPalette) { resetCustomLightThemeDialog = true }

                        DarkPaletteEntries(search, darkPalette) { resetCustomDarkThemeDialog = true }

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

private class UiPaletteInputs(
    val background0: MutableState<Int>,
    val background1: MutableState<Int>,
    val background2: MutableState<Int>,
    val background3: MutableState<Int>,
    val background4: MutableState<Int>,
    val text: MutableState<Int>,
    val textSecondary: MutableState<Int>,
    val textDisabled: MutableState<Int>,
    val iconButtonPlayer: MutableState<Int>,
    val accent: MutableState<Int>,
)

@Composable
private fun rememberLightPalette(): UiPaletteInputs = UiPaletteInputs(
    background0 = rememberPreference(customThemeLight_Background0Key, DefaultLightColorPalette.background0.hashCode()),
    background1 = rememberPreference(customThemeLight_Background1Key, DefaultLightColorPalette.background1.hashCode()),
    background2 = rememberPreference(customThemeLight_Background2Key, DefaultLightColorPalette.background2.hashCode()),
    background3 = rememberPreference(customThemeLight_Background3Key, DefaultLightColorPalette.background3.hashCode()),
    background4 = rememberPreference(customThemeLight_Background4Key, DefaultLightColorPalette.background4.hashCode()),
    text = rememberPreference(customThemeLight_TextKey, DefaultLightColorPalette.text.hashCode()),
    textSecondary = rememberPreference(customThemeLight_textSecondaryKey, DefaultLightColorPalette.textSecondary.hashCode()),
    textDisabled = rememberPreference(customThemeLight_textDisabledKey, DefaultLightColorPalette.textDisabled.hashCode()),
    iconButtonPlayer = rememberPreference(customThemeLight_iconButtonPlayerKey, DefaultLightColorPalette.iconButtonPlayer.hashCode()),
    accent = rememberPreference(customThemeLight_accentKey, DefaultLightColorPalette.accent.hashCode()),
)

@Composable
private fun LightPaletteEntries(
    search: Search,
    palette: UiPaletteInputs,
    onReset: () -> Unit,
) {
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
        R.string.theme_light_palette_background_1_description, palette.background0,
    )
    PaletteColorSetting(
        search, lightPaletteMatches, "ui.theme.color_background_2",
        R.string.settings_theme_background_2_color_label,
        R.string.theme_light_palette_background_2_description, palette.background1,
    )
    PaletteColorSetting(
        search, lightPaletteMatches, "ui.theme.color_background_3",
        R.string.settings_theme_background_3_color_label,
        R.string.theme_light_palette_background_3_description, palette.background2,
    )
    PaletteColorSetting(
        search, lightPaletteMatches, "ui.theme.color_background_4",
        R.string.settings_theme_background_4_color_label,
        R.string.theme_light_palette_background_4_description, palette.background3,
    )
    PaletteColorSetting(
        search, lightPaletteMatches, "ui.theme.color_background_5",
        R.string.settings_theme_background_5_color_label,
        R.string.theme_light_palette_background_5_description, palette.background4,
    )
    PaletteColorSetting(
        search, lightPaletteMatches, "ui.theme.color_text",
        R.string.settings_theme_primary_text_color_label,
        R.string.theme_light_palette_text_description, palette.text,
    )
    PaletteColorSetting(
        search, lightPaletteMatches, "ui.theme.color_text_secondary",
        R.string.settings_theme_secondary_text_color_label,
        R.string.theme_light_palette_text_secondary_description, palette.textSecondary,
    )
    PaletteColorSetting(
        search, lightPaletteMatches, "ui.theme.color_text_disabled",
        R.string.settings_theme_disabled_text_color_label,
        R.string.theme_light_palette_text_disabled_description, palette.textDisabled,
    )
    PaletteColorSetting(
        search, lightPaletteMatches, "ui.theme.color_icon_button_player",
        R.string.settings_theme_player_button_icon_color_label,
        R.string.theme_light_palette_icon_button_player_description, palette.iconButtonPlayer,
    )
    PaletteColorSetting(
        search, lightPaletteMatches, "ui.theme.color_accent",
        R.string.settings_theme_accent_color_label,
        R.string.theme_light_palette_accent_description, palette.accent,
    )

    if (search.matchesSetting(LightResetLabels)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.theme.title_reset_customized_light_colors"),
            title = stringResource(R.string.settings_theme_light_colors_reset_title),
            text = stringResource(R.string.settings_theme_light_colors_reset_description),
            icon = R.drawable.trash,
            onClick = onReset
        )
    }
}

@Composable
private fun rememberDarkPalette(): UiPaletteInputs = UiPaletteInputs(
    background0 = rememberPreference(customThemeDark_Background0Key, DefaultDarkColorPalette.background0.hashCode()),
    background1 = rememberPreference(customThemeDark_Background1Key, DefaultDarkColorPalette.background1.hashCode()),
    background2 = rememberPreference(customThemeDark_Background2Key, DefaultDarkColorPalette.background2.hashCode()),
    background3 = rememberPreference(customThemeDark_Background3Key, DefaultDarkColorPalette.background3.hashCode()),
    background4 = rememberPreference(customThemeDark_Background4Key, DefaultDarkColorPalette.background4.hashCode()),
    text = rememberPreference(customThemeDark_TextKey, DefaultDarkColorPalette.text.hashCode()),
    textSecondary = rememberPreference(customThemeDark_textSecondaryKey, DefaultDarkColorPalette.textSecondary.hashCode()),
    textDisabled = rememberPreference(customThemeDark_textDisabledKey, DefaultDarkColorPalette.textDisabled.hashCode()),
    iconButtonPlayer = rememberPreference(customThemeDark_iconButtonPlayerKey, DefaultDarkColorPalette.iconButtonPlayer.hashCode()),
    accent = rememberPreference(customThemeDark_accentKey, DefaultDarkColorPalette.accent.hashCode()),
)

@Composable
private fun DarkPaletteEntries(
    search: Search,
    palette: UiPaletteInputs,
    onReset: () -> Unit,
) {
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
        R.string.theme_dark_palette_background_1_description, palette.background0,
    )
    PaletteColorSetting(
        search, darkPaletteMatches, "ui.theme.color_background_2.dark",
        R.string.settings_theme_background_2_color_label,
        R.string.theme_dark_palette_background_2_description, palette.background1,
    )
    PaletteColorSetting(
        search, darkPaletteMatches, "ui.theme.color_background_3.dark",
        R.string.settings_theme_background_3_color_label,
        R.string.theme_dark_palette_background_3_description, palette.background2,
    )
    PaletteColorSetting(
        search, darkPaletteMatches, "ui.theme.color_background_4.dark",
        R.string.settings_theme_background_4_color_label,
        R.string.theme_dark_palette_background_4_description, palette.background3,
    )
    PaletteColorSetting(
        search, darkPaletteMatches, "ui.theme.color_background_5.dark",
        R.string.settings_theme_background_5_color_label,
        R.string.theme_dark_palette_background_5_description, palette.background4,
    )
    PaletteColorSetting(
        search, darkPaletteMatches, "ui.theme.color_text.dark",
        R.string.settings_theme_primary_text_color_label,
        R.string.theme_dark_palette_text_description, palette.text,
    )
    PaletteColorSetting(
        search, darkPaletteMatches, "ui.theme.color_text_secondary.dark",
        R.string.settings_theme_secondary_text_color_label,
        R.string.theme_dark_palette_text_secondary_description, palette.textSecondary,
    )
    PaletteColorSetting(
        search, darkPaletteMatches, "ui.theme.color_text_disabled.dark",
        R.string.settings_theme_disabled_text_color_label,
        R.string.theme_dark_palette_text_disabled_description, palette.textDisabled,
    )
    PaletteColorSetting(
        search, darkPaletteMatches, "ui.theme.color_icon_button_player.dark",
        R.string.settings_theme_player_button_icon_color_label,
        R.string.theme_dark_palette_icon_button_player_description, palette.iconButtonPlayer,
    )
    PaletteColorSetting(
        search, darkPaletteMatches, "ui.theme.color_accent.dark",
        R.string.settings_theme_accent_color_label,
        R.string.theme_dark_palette_accent_description, palette.accent,
    )
    if (search.matchesSetting(DarkResetLabels)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("ui.theme.title_reset_customized_dark_colors"),
            title = stringResource(R.string.settings_theme_dark_colors_reset_title),
            text = stringResource(R.string.settings_theme_dark_colors_reset_description),
            icon = R.drawable.trash,
            onClick = onReset
        )
    }
}

@Composable
private fun PaletteSelectionEntry(
    search: Search,
    context: Context,
    colorPaletteNameState: MutableState<ColorPaletteName>,
) {
    val colorPaletteName by colorPaletteNameState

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
}

@Composable
private fun PaletteModeEntry(
    search: Search,
    themeModeEnabled: Boolean,
    colorPaletteModeState: MutableState<ColorPaletteMode>,
) {
    var colorPaletteMode by colorPaletteModeState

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
}

@Composable
private fun PaletteColorSourceEntries(
    search: Search,
    brightnessSearchMatch: Boolean,
    brightnessTitle: String,
    brightnessDescription: String,
    colorPaletteNameState: MutableState<ColorPaletteName>,
    respectThemeBrightnessState: MutableState<Boolean>,
    customColorState: MutableState<Int>,
) {
    val colorPaletteName by colorPaletteNameState
    var respectThemeBrightness by respectThemeBrightnessState
    var customColor by customColorState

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
}
