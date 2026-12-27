package app.n_zik.android.feature.settings.components.appearance.preview.downloads

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreEmptyMessage
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreLoadingLine
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreSectionHeader
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreText
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeCardSurface
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreCard
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreSection

internal fun LazyGridScope.downloadedThemeItems(
    builtIn: SavedTheme,
    downloadedGroups: Map<ThemeStoreSection, List<SavedTheme>>,
    query: () -> String,
    verifiedIds: Set<Long>?,
    section: ThemeStoreSection?,
    emptyContentHeight: () -> Dp,
    tabContentModifier: Modifier,
    catalog: ThemeStoreCatalog,
    glass: Boolean,
    refreshVersion: () -> Int,
    onSeeAll: (ThemeStoreSection) -> Unit,
    onOpenTheme: (StoreTheme) -> Unit,
) {
    val categories = ThemeStoreSection.entries.filter {
        it.downloaded && (section == null || section == it) && !downloadedGroups[it].isNullOrEmpty()
    }
    if (categories.isEmpty()) {
        item(key = "downloaded-search-empty", span = { GridItemSpan(maxLineSpan) }) {
            Box(tabContentModifier.fillMaxWidth()) {
                if (query().isNotBlank()) {
                    SearchEmptyFeedback(query(), empty = true, loading = forceLoadingShimmerPreview())
                    SearchEmptySpace(Modifier.heightIn(min = emptyContentHeight()))
                } else {
                    StoreEmptyMessage(R.string.theme_store_no_results, Modifier.heightIn(min = emptyContentHeight()))
                }
            }
        }
    }
    categories.forEach { category ->
        val group = downloadedGroups.getValue(category)
        if (section == null) {
            item(key = "download-section-${category.routeKey}", span = { GridItemSpan(maxLineSpan) }) {
                Box(tabContentModifier.animateItem().fillMaxWidth()) {
                    StoreSectionHeader(category.label) { onSeeAll(category) }
                }
            }
        }
        items(group, key = { "${category.routeKey}:${it.id}" }) { saved ->
            val theme = saved.theme
            if (theme == null) {
                ThemeCardSurface(modifier = tabContentModifier.animateItem()) {
                    Box(Modifier.padding(12.dp)) {
                        if (forceLoadingShimmerPreview()) StoreLoadingLine(saved.name, typography().s)
                        else StoreText(saved.name, marquee = true)
                    }
                }
            } else {
                val stock = saved.id == builtIn.id
                ThemeStoreCard(
                    theme, catalog, glass,
                    official = stock || (!saved.imported && theme.author.githubId in verifiedIds.orEmpty()),
                    showLocalCreator = stock || saved.imported,
                    modifier = tabContentModifier.animateItem(),
                    refreshVersion = refreshVersion(),
                    onOpen = { onOpenTheme(theme) },
                )
            }
        }
    }
}
