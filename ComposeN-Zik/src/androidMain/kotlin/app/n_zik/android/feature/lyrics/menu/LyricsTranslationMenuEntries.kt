package app.n_zik.android.feature.lyrics.menu

import app.n_zik.android.design.menu.entries.EnumSettingEntry
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.entries.ToggleSettingEntry
import app.n_zik.android.design.menu.entries.animatedMenuItem
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.core.configuration.contentTranslationChoices

@Composable
internal fun LyricsSettingsMenu.LyricsTranslationListEntries(
    translateEnabled: MutableState<Boolean>,
    translationLanguage: MutableState<Languages>,
    romanization: MutableState<Boolean>,
    secondLine: MutableState<Boolean>,
) {
    var otherLanguageApp by translationLanguage
    var romanizationEnabled by romanization
    var showSecondLine by secondLine

    MenuSectionTitle(stringResource(R.string.lyrics_translation_section_title))

    // Translate Toggle
    ToggleSettingEntry(
        title = stringResource(R.string.lyrics_action_translate_to_language_format, otherLanguageApp.text),
        subtitle = otherLanguageApp.text,
        icon = R.drawable.translate,
        isChecked = translateEnabled.value,
        onCheckedChange = { translateEnabled.value = it }
    )

    // Translate Language
    EnumSettingEntry(
        title = stringResource(R.string.lyrics_action_choose_translation_language),
        icon = R.drawable.translate,
        selectedValue = otherLanguageApp,
        values = contentTranslationChoices,
        valueText = { it.text },
        onValueSelected = { lang ->
            otherLanguageApp = lang
            translateEnabled.value = true
        }
    )

    // Romanization
    ToggleSettingEntry(
        title = stringResource(R.string.lyrics_action_toggle_romanization),
        icon = R.drawable.text,
        isChecked = romanizationEnabled,
        onCheckedChange = { romanizationEnabled = it }
    )

    // Show Second Line
    ToggleSettingEntry(
        title = stringResource(R.string.lyrics_translation_second_line_label),
        icon = R.drawable.close,
        isChecked = showSecondLine,
        onCheckedChange = { showSecondLine = it }
    )
}

internal fun LazyGridScope.lyricsTranslationGridEntries(
    menu: LyricsSettingsMenu,
    translateEnabled: MutableState<Boolean>,
    translationLanguage: MutableState<Languages>,
    romanization: MutableState<Boolean>,
    secondLine: MutableState<Boolean>,
) = with(menu) {
    var otherLanguageApp by translationLanguage
    var romanizationEnabled by romanization
    var showSecondLine by secondLine

    animatedMenuItem(R.string.lyrics_translation_section_title, fullWidth = true) { MenuSectionTitle(stringResource(R.string.lyrics_translation_section_title)) }

    // Translate Toggle
    animatedMenuItem(R.string.lyrics_action_translate_to_language_format) {
        ToggleSettingEntry(
            title = stringResource(R.string.lyrics_action_translate_to_language_format, otherLanguageApp.text),
            subtitle = otherLanguageApp.text,
            icon = R.drawable.translate,
            isChecked = translateEnabled.value,
            onCheckedChange = { translateEnabled.value = it }
        )
    }

    // Translate Language
    animatedMenuItem(R.string.lyrics_action_choose_translation_language) {
        EnumSettingEntry(
            title = stringResource(R.string.lyrics_action_choose_translation_language),
            icon = R.drawable.translate,
            selectedValue = otherLanguageApp,
            values = contentTranslationChoices,
            valueText = { it.text },
            onValueSelected = { lang ->
                otherLanguageApp = lang
                translateEnabled.value = true
            }
        )
    }

    // Romanization
    animatedMenuItem(R.string.lyrics_action_toggle_romanization) {
        ToggleSettingEntry(
            title = stringResource(R.string.lyrics_action_toggle_romanization),
            icon = R.drawable.text,
            isChecked = romanizationEnabled,
            onCheckedChange = { romanizationEnabled = it }
        )
    }

    // Show Second Line
    animatedMenuItem(R.string.lyrics_translation_second_line_label) {
        ToggleSettingEntry(
            title = stringResource(R.string.lyrics_translation_second_line_label),
            icon = R.drawable.close,
            isChecked = showSecondLine,
            onCheckedChange = { showSecondLine = it }
        )
    }
}
