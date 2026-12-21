package app.n_zik.android.feature.settings.components.appearance.preview.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.feature.search.components.bar.UnifiedSearchBar

internal fun LazyGridScope.themeStoreLibrarySearch(
    downloaded: Boolean,
    query: () -> TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    tabContentModifier: Modifier,
    downloadedFilters: @Composable () -> Unit,
) {
    item(key = "store-tab-search", span = { GridItemSpan(maxLineSpan) }) {
        Column(tabContentModifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            UnifiedSearchBar(
                input = query(),
                onInputChanged = onQueryChange,
                placeholderRes = if (downloaded) R.string.theme_store_search_downloaded else R.string.theme_store_search_following,
                modifier = Modifier.fillMaxWidth(),
                onClear = { onQueryChange(TextFieldValue()) },
                textFieldTestTag = if (downloaded) "themeStoreDownloadedSearch" else "themeStoreFollowingSearch",
            )
            if (downloaded) downloadedFilters()
        }
    }
}
