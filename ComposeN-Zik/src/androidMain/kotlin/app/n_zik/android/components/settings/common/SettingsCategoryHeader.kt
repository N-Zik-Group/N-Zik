package app.n_zik.android.components.settings.common

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.components.search.SearchHistorySection
import app.n_zik.android.components.tab.Search

@Composable
internal fun SettingsCategoryHeader(
    category: SettingsCategory,
    search: Search,
    searchFocus: SettingsSearchFocus,
    history: State<List<String>>,
    onSearch: () -> Unit,
    onQueryClick: (String) -> Unit,
    onQueryDelete: (String) -> Unit,
    onQueryDeleteAll: () -> Unit,
) {
    Column {
        settingsSearchTitle(searchFocus, category.labelRes, category.iconRes)
        settingsSearchDescription(searchFocus) {
            SettingsPageDescription(stringResource(category.descriptionRes))
        }
        if (category.id != "about") {
            search.SearchBar(
                this,
                barPadding = searchFocus.barPadding,
                placeholderRes = R.string.settings_global_search_hint,
                onSearch = onSearch,
            )
            SearchHistorySection(
                visible = search.isFocused && filterSettingsSearchHistory(history.value, search.inputValue).isNotEmpty(),
                queries = filterSettingsSearchHistory(history.value, search.inputValue),
                allQueries = history.value,
                onQueryClick = onQueryClick,
                onQueryDelete = onQueryDelete,
                onQueryDeleteAll = onQueryDeleteAll,
            )
        }
    }
}
