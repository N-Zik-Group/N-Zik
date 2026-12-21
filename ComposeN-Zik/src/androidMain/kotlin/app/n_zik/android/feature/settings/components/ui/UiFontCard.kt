package app.n_zik.android.feature.settings.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.normalizedSettingsText
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.data.settings.applyFontPaddingKey
import app.n_zik.android.data.settings.fontTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.useSystemFontKey

/** Owns the font settings and their local dialogs. */
@Composable
internal fun UiFontCard(search: Search) {
    var fontType by rememberPreference(fontTypeKey, FontType.Rubik)
    var useSystemFont by rememberPreference(useSystemFontKey, false)
    var applyFontPadding by rememberPreference(applyFontPaddingKey, false)

    val query = normalizedSettingsText(search.inputValue)
    val title = stringResource(R.string.settings_use_font_type)
    val groupTitle = stringResource(R.string.settings_group_app_typography)
    fun matches(vararg values: String) = values.any { normalizedSettingsText(it).contains(query) }

    val showGroup = matches(title, groupTitle)
    val showFontType = showGroup || matches(stringResource(R.string.interface_font_type_description)) ||
        FontType.entries.any { matches(it.name) }
    val showSystemFont = showGroup || matches(
        stringResource(R.string.settings_font_use_system_label),
        stringResource(R.string.settings_font_use_system_description),
    )
    val showFontPadding = showGroup || matches(
        stringResource(R.string.settings_font_include_padding_label),
        stringResource(R.string.settings_font_include_padding_description),
    )

    AnimatedVisibility(
        visible = showFontType || showSystemFont || showFontPadding,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("ui.card.font"),
            title = title,
            groupTitleRes = R.string.settings_group_app_typography,
            icon = R.drawable.text,
            content = {
                var showFontDialog by remember { mutableStateOf(false) }
                if (showFontType) {
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("ui.settings_use_font_type.settings_use_font_type"),
                        title = stringResource(R.string.settings_use_font_type),
                        text = stringResource(if (useSystemFont) R.string.settings_font_use_system_description
                            else R.string.interface_font_type_description),
                        selectedValueText = fontType.name.takeUnless { useSystemFont },
                        icon = R.drawable.text,
                        isEnabled = !useSystemFont,
                        onClick = { showFontDialog = true }
                    )
                }
                DialogPresence(visible = showFontDialog && !useSystemFont) {
                    ValueSelectorDialog(
                        title = stringResource(R.string.settings_use_font_type),
                        selectedValue = fontType,
                        onValueSelected = { fontType = it },
                        valueText = { it.name },
                        values = FontType.values().toList(),
                        onDismiss = { showFontDialog = false }
                    )
                }

                if (showSystemFont) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("ui.settings_use_font_type.use_system_font"),
                        title = stringResource(R.string.settings_font_use_system_label),
                        text = stringResource(R.string.settings_font_use_system_description),
                        isChecked = useSystemFont,
                        onCheckedChange = { useSystemFont = it },
                        icon = R.drawable.settings
                    )
                }

                if (showFontPadding) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("ui.settings_use_font_type.apply_font_padding"),
                        title = stringResource(R.string.settings_font_include_padding_label),
                        text = stringResource(R.string.settings_font_include_padding_description),
                        isChecked = applyFontPadding,
                        onCheckedChange = { applyFontPadding = it },
                        icon = R.drawable.resize
                    )
                }


            }
        )
    }
}
