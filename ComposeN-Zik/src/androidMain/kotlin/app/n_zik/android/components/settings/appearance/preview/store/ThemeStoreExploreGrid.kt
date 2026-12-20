package app.n_zik.android.components.settings.appearance.preview.store

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.components.search.SearchEmptySpace
import app.n_zik.android.components.search.UnifiedSearchBar
import app.n_zik.android.components.settings.appearance.preview.StoreEmptyMessage
import app.n_zik.android.components.settings.appearance.preview.StoreSectionHeader
import app.n_zik.android.components.settings.appearance.preview.ThemeStoreSection
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.common.controls.SettingsDescription
import app.n_zik.android.components.ui.buttons.UiRetryButton
import app.n_zik.android.components.ui.loading.LazyShimmer
import app.n_zik.android.components.ui.loading.ShimmerRows
import app.n_zik.android.components.ui.loading.forceLoadingShimmerPreview

internal fun LazyGridScope.exploreThemeSearch(
    tabContentModifier: Modifier,
    query: () -> TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    tags: List<String>,
    effectiveTag: String?,
    selectedTags: List<String>,
    onTagChange: (String?) -> Unit,
    onAdvancedTagsChange: (List<String>) -> Unit,
) {
    item(key = "store-search", span = { GridItemSpan(maxLineSpan) }) {
        Box(tabContentModifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UnifiedSearchBar(
                    input = query(),
                    onInputChanged = onQueryChange,
                    placeholderRes = R.string.theme_store_search,
                    modifier = Modifier.fillMaxWidth(),
                    onClear = { onQueryChange(TextFieldValue()) },
                    textFieldTestTag = "themeStoreSearch",
                )
                StoreTagFilters(tags, effectiveTag, selectedTags, onTagChange, onAdvancedTagsChange)
            }
        }
    }
}

internal fun LazyGridScope.exploreThemeStatus(
    themeFade: ShimmerRows,
    statusModifier: Modifier,
    tabContentModifier: Modifier,
    hasThemes: () -> Boolean,
    loading: () -> Boolean,
    hasResults: Boolean,
    hasExploreQuery: Boolean,
    creatorsPending: Boolean,
    query: () -> String,
    emptyContentHeight: () -> Dp,
    onRetry: () -> Unit,
) {
    if (!hasThemes()) {
        if (loading()) {
            items(4, key = { "theme-loading:$it" }) { LazyShimmer(themeFade) { ThemeStoreCardPlaceholder(tabContentModifier) } }
        } else item(span = { GridItemSpan(maxLineSpan) }) {
            Column(tabContentModifier.then(statusModifier).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                SettingsDescription(
                    stringResource(R.string.theme_store_catalog_unavailable),
                    Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                UiRetryButton(onClick = onRetry)
            }
        }
    }
    if (!hasResults && hasThemes()) item(key = "store-search-empty", span = { GridItemSpan(maxLineSpan) }) {
        Box(tabContentModifier.then(statusModifier).fillMaxWidth()) {
            if (hasExploreQuery) {
                SearchEmptyFeedback(
                    query(),
                    empty = true,
                    loading = loading() || creatorsPending || forceLoadingShimmerPreview(),
                )
                SearchEmptySpace(Modifier.heightIn(min = emptyContentHeight()))
            } else {
                StoreEmptyMessage(R.string.theme_store_no_results, Modifier.heightIn(min = emptyContentHeight()))
            }
        }
    }
}

internal fun LazyGridScope.exploreThemeItems(
    themeModifier: Modifier,
    section: ThemeStoreSection?,
    isPreviewSection: Boolean,
    filtered: List<StoreTheme>,
    authorIds: List<Long>,
    matchingCreators: List<Long>,
    verifiedIds: Set<Long>?,
    tabContentModifier: Modifier,
    onSeeAll: (ThemeStoreSection) -> Unit,
    themeCard: @Composable (StoreTheme, Modifier) -> Unit,
    creatorCard: @Composable (Long) -> Unit,
) {
    if (isPreviewSection) {
        ThemeStoreSection.entries.filter { it != ThemeStoreSection.Authors && !it.downloaded }.forEach { category ->
            val matches = filtered.filter { category.includes(it, verifiedIds) }
            if (matches.isNotEmpty()) {
                item(key = "section:${category.routeKey}", span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        themeModifier.animateItem(fadeInSpec = null).fillMaxWidth()
                            .padding(top = if (category == ThemeStoreSection.New) 0.dp else 20.dp),
                    ) {
                        StoreSectionHeader(category.label) { onSeeAll(category) }
                    }
                }
                items(matches.take(4), key = { "${category.routeKey}:${it.themeId}" }) { theme ->
                    themeCard(theme, themeModifier.animateItem(fadeInSpec = null))
                }
            }
        }
        if (authorIds.isNotEmpty()) {
            item(key = "section:authors", span = { GridItemSpan(maxLineSpan) }) {
                Box(tabContentModifier.animateItem().fillMaxWidth().padding(top = 20.dp)) {
                    StoreSectionHeader(R.string.theme_store_authors) { onSeeAll(ThemeStoreSection.Authors) }
                }
            }
            items(authorIds.take(4), key = { "creator:$it" }, span = { GridItemSpan(maxLineSpan) }) { id ->
                Box(tabContentModifier.animateItem()) {
                    creatorCard(id)
                }
            }
        }
    } else {
        if (matchingCreators.isNotEmpty()) {
            item(key = "search-creators", span = { GridItemSpan(maxLineSpan) }) {
                Box(tabContentModifier.animateItem(fadeInSpec = tween(200), fadeOutSpec = tween(150))) {
                    StoreSectionHeader(R.string.theme_store_authors)
                }
            }
            items(matchingCreators, key = { "creator-result:$it" }, span = { GridItemSpan(maxLineSpan) }) { id ->
                Box(tabContentModifier.animateItem(fadeInSpec = tween(200), fadeOutSpec = tween(150))) {
                    creatorCard(id)
                }
            }
        }
        if (section == null && filtered.isNotEmpty()) item(key = "theme-search-results", span = { GridItemSpan(maxLineSpan) }) {
            Box(themeModifier.animateItem(fadeInSpec = null).fillMaxWidth()) {
                StoreSectionHeader(R.string.theme_store_results)
            }
        }
        items(filtered, key = { it.themeId }) { theme ->
            themeCard(theme, themeModifier.animateItem(fadeInSpec = null, fadeOutSpec = tween(150)))
        }
    }
}
