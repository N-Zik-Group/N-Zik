package app.n_zik.android.feature.settings.components.common.categories

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.controls.LocalSettingsCardGroupTitle
import app.n_zik.android.feature.settings.components.common.controls.LocalSettingsCardSlots
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSlots
import app.n_zik.android.feature.settings.components.common.navigation.InterfaceSettingsShortcuts
import app.n_zik.android.feature.settings.components.common.registry.SettingsCardRegistryEntry
import app.n_zik.android.feature.settings.components.common.registry.SettingsCategories
import app.n_zik.android.feature.settings.components.common.registry.SettingsPageItem
import app.n_zik.android.feature.settings.components.common.reset.DOWNLOAD_RESET_SCOPE
import app.n_zik.android.feature.settings.components.common.reset.LISTEN_TOGETHER_RESET_SCOPE
import app.n_zik.android.feature.settings.components.common.reset.PLAYBACK_RESET_SCOPE
import app.n_zik.android.feature.settings.components.common.reset.PRIVACY_RESET_SCOPE
import app.n_zik.android.feature.settings.components.common.reset.REWIND_RESET_SCOPE
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetCard
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsResetScope
import app.n_zik.android.feature.settings.components.common.search.SettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.settingsSearchContentVisibility
import app.n_zik.android.feature.settings.components.data.DataResetAction

internal fun LazyListScope.interfaceShortcutsItem(
    showInterfaceShortcuts: Boolean,
    searchFocus: SettingsSearchFocus,
    onNavigate: (SettingsPageItem) -> Unit,
) {
    if (showInterfaceShortcuts) {
        item(key = "interface-shortcuts", contentType = "card") {
            Column(Modifier.animateItem().settingsSearchContentVisibility(searchFocus.contentAlpha)) {
                InterfaceSettingsShortcuts(onNavigate)
            }
        }
    }
}

internal fun LazyListScope.settingsCategoryCardItems(
    rows: List<Pair<Int, Int>>,
    groupTitles: Map<Int, Int?>,
    slots: Map<Int, SettingsCardSlots>,
    searchFocus: SettingsSearchFocus,
) {
    items(rows, key = { (tab, title) -> "$tab:$title" }, contentType = { "card" }) { (tab, title) ->
        CompositionLocalProvider(
            LocalSettingsCardGroupTitle provides groupTitles[title],
            LocalSettingsResetScope provides (SettingsCategories.firstOrNull { it.tab == tab }?.labelRes ?: R.string.settings_category_privacy),
        ) {
            Column(Modifier.animateItem().settingsSearchContentVisibility(searchFocus.contentAlpha)) {
                slots.getValue(tab).content[title]?.value?.invoke()
            }
        }
    }
}

internal fun settingsCategoryResetScopes(
    categoryId: String,
    isSearching: Boolean,
    cards: List<SettingsCardRegistryEntry>,
): List<Int> =
    when {
        isSearching -> emptyList()
        categoryId == "downloads" -> listOf(DOWNLOAD_RESET_SCOPE)
        categoryId == "rewind" -> listOf(REWIND_RESET_SCOPE)
        categoryId == "system" -> cards.filter { it.titleRes == R.string.settings_reset }.map { it.tab } +
            listOf(DOWNLOAD_RESET_SCOPE, LISTEN_TOGETHER_RESET_SCOPE, PLAYBACK_RESET_SCOPE, PRIVACY_RESET_SCOPE, REWIND_RESET_SCOPE)
        else -> emptyList()
    }

internal fun LazyListScope.settingsCategoryResetItem(
    resetScopes: List<Int>,
    target: String,
    searchFocus: SettingsSearchFocus,
    requestPlayerRestart: () -> Unit,
    allowAllSettings: Boolean,
    dataReset: DataResetAction,
    resetContent: @Composable (Int) -> Unit,
) {
    if (resetScopes.isNotEmpty()) {
        item(key = "reset", contentType = "reset") {
            Column(Modifier.animateItem().settingsSearchContentVisibility(searchFocus.contentAlpha)) {
                SettingsResetCard(
                    resetScopes,
                    target,
                    onRestartRequired = requestPlayerRestart,
                    allowAllSettings = allowAllSettings,
                    dataResetAction = dataReset,
                ) { tab ->
                    CompositionLocalProvider(
                        LocalSettingsCardSlots provides null,
                        LocalSettingsResetScope provides SettingsCategories.first { it.tab == tab }.labelRes,
                    ) {
                        resetContent(tab)
                    }
                }
            }
        }
    }
}
