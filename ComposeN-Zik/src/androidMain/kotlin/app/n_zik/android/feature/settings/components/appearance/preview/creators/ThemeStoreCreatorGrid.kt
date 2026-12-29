package app.n_zik.android.feature.settings.components.appearance.preview.creators

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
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
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile
import app.n_zik.android.design.buttons.UiRetryButton
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.feature.search.components.bar.UnifiedSearchBar
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.settings.components.appearance.preview.store.CreatorProfilePlaceholder
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreEmptyMessage
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreCardPlaceholder
import app.n_zik.android.feature.settings.components.appearance.preview.store.matchesStoreSearchTerm
import app.n_zik.android.feature.settings.components.appearance.preview.store.storeSearchTerm
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription

internal fun LazyGridScope.creatorDetailItems(
    authorFade: ShimmerRows,
    themeFade: ShimmerRows,
    profileModifier: Modifier,
    statusModifier: Modifier,
    profile: CreatorProfile?,
    authored: List<StoreTheme>,
    catalog: ThemeStoreCatalog,
    ownCreatorId: Long?,
    query: () -> TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    hasThemes: () -> Boolean,
    loading: () -> Boolean,
    themesPending: Boolean,
    creatorsPending: Boolean,
    creatorsFailed: () -> Boolean,
    emptyContentHeight: () -> Dp,
    isOfficial: Boolean,
    isFollowing: () -> Boolean,
    publicationAlerts: () -> Boolean,
    onTogglePublicationAlerts: () -> Unit,
    toggleFollow: (StoreAuthor) -> Unit,
    onEditCreator: () -> Unit,
    retryCatalog: () -> Unit,
    themeCard: @Composable LazyGridItemScope.(StoreTheme) -> Unit,
) {
    val term = storeSearchTerm(query().text)
    val matchingThemes = authored.filter { it.title.matchesStoreSearchTerm(term) }
    val author = profile?.let { StoreAuthor(it.githubId, it.login) } ?: authored.firstOrNull()?.author
    if (author != null) {
        item(key = "creator-profile", span = { GridItemSpan(maxLineSpan) }) {
            Box(profileModifier) {
                CreatorProfileHeader(
                    onEditProfile = onEditCreator.takeIf { author.githubId == ownCreatorId },
                    profile = profile,
                    author = author,
                    themeCount = authored.size.takeIf { hasThemes() },
                    catalog = catalog,
                    followed = isFollowing(),
                    themeCountPending = themesPending,
                    query = query(),
                    onQueryChanged = onQueryChange,
                    official = isOfficial,
                    publicationAlerts = publicationAlerts(),
                    canSetPublicationAlerts = hasThemes(),
                    onTogglePublicationAlerts = onTogglePublicationAlerts,
                ) {
                    toggleFollow(author)
                }
            }
        }
        if (hasThemes() && matchingThemes.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyCreatorThemes(statusModifier, query, loading, emptyContentHeight)
            }
        }
        if (!loading() && !hasThemes()) {
            item(key = "creator-theme-error", span = { GridItemSpan(maxLineSpan) }) {
                Box(statusModifier) { StoreCatalogFailure(retryCatalog) }
            }
        }
        items(matchingThemes, key = { it.themeId }, itemContent = themeCard)
    }
    if (author == null) {
        missingCreatorItems(
            authorFade = authorFade,
            themesPending = themesPending,
            creatorsPending = creatorsPending,
            query = query,
            onQueryChange = onQueryChange,
            profileModifier = profileModifier,
            creatorsFailed = creatorsFailed,
            hasThemes = hasThemes,
            retryCatalog = retryCatalog,
            emptyContentHeight = emptyContentHeight,
        )
    }
    if (themesPending) {
        items(4, key = { "creator-theme-loading:$it" }, contentType = { "theme-placeholder" }) {
            LazyShimmer(themeFade) { ThemeStoreCardPlaceholder() }
        }
    }
}

@Composable
internal fun StoreCatalogFailure(onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SettingsDescription(stringResource(R.string.theme_store_catalog_unavailable), textAlign = TextAlign.Center)
        UiRetryButton(onClick = onRetry)
    }
}

@Composable
private fun EmptyCreatorThemes(
    statusModifier: Modifier,
    query: () -> TextFieldValue,
    loading: () -> Boolean,
    emptyContentHeight: () -> Dp,
) {
    Box(statusModifier) {
        if (query().text.isNotBlank()) {
            SearchEmptyFeedback(query().text, empty = true, loading = loading() || forceLoadingShimmerPreview())
            SearchEmptySpace(Modifier.heightIn(min = emptyContentHeight()))
        } else {
            StoreEmptyMessage(R.string.theme_store_no_published_themes, Modifier.heightIn(min = emptyContentHeight()))
        }
    }
}

private fun LazyGridScope.missingCreatorItems(
    authorFade: ShimmerRows,
    themesPending: Boolean,
    creatorsPending: Boolean,
    query: () -> TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    profileModifier: Modifier,
    creatorsFailed: () -> Boolean,
    hasThemes: () -> Boolean,
    retryCatalog: () -> Unit,
    emptyContentHeight: () -> Dp,
) {
    if (themesPending || creatorsPending) {
        item(key = "creator-profile-loading", span = { GridItemSpan(maxLineSpan) }) {
            LazyShimmer(authorFade) { CreatorProfilePlaceholder() }
        }
    }
    item(key = "creator-profile-status", span = { GridItemSpan(maxLineSpan) }) {
        when {
            themesPending || creatorsPending -> Column {
                UnifiedSearchBar(
                    input = query(),
                    onInputChanged = onQueryChange,
                    placeholderRes = R.string.theme_store_search_creator_themes,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    onClear = { onQueryChange(TextFieldValue()) },
                )
            }
            else -> Box(profileModifier) {
                if (creatorsFailed() || !hasThemes()) StoreCatalogFailure(retryCatalog)
                else StoreEmptyMessage(
                    R.string.theme_store_no_published_themes,
                    Modifier.heightIn(min = emptyContentHeight()),
                )
            }
        }
    }
}
