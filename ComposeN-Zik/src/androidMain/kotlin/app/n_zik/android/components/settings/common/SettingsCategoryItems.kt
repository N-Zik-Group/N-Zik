package app.n_zik.android.components.settings.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import app.n_zik.android.R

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
