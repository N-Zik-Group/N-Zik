package app.n_zik.android.ui.screens.searchresult

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.OfflineContent
import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.components.search.SearchEmptySpace
import app.n_zik.android.components.search.SearchNoResults
import app.n_zik.android.components.search.SearchResultContent
import app.n_zik.android.components.search.rememberSearchResultOpacity
import app.n_zik.android.components.ui.screens.CollectionRetryStatus
import app.n_zik.android.compose.persist.persist
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.ContentType
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.innertube.Innertube

@Composable
private fun <T : Innertube.Item> rememberItemsPageProjection(
    items: List<T>,
    type: ContentType,
    parentalControl: Boolean,
    suppliedRows: OnlineSearchTrackRows?,
    scopeTag: String,
): ItemsPageProjection<T> {
    val rows = if (parentalControl && suppliedRows == null) {
        val ids = remember(items) { items.onlineSearchTrackIds() }
        rememberOnlineSearchTrackRows(ids, scopeTag)
    } else suppliedRows
    return remember(items, type, parentalControl, rows) {
        projectItemsPage(items, type, parentalControl, rows)
    }
}

@Composable
private fun ItemsPageRetry(onRetry: () -> Unit) {
    CollectionRetryStatus(
        message = stringResource(R.string.common_load_failed),
        onRetry = onRetry,
    )
}

/** Chrome clearance is supplied by the page host and shared by loading and loaded content. */
@ExperimentalAnimationApi
@Composable
internal fun <T : Innertube.Item> ItemsPage(
    tag: String,
    headerContent: @Composable (textButton: (@Composable () -> Unit)?) -> Unit,
    itemContent: @Composable LazyItemScope.(T) -> Unit,
    itemPlaceholderContent: @Composable (T?) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(bottom = Dimensions.bottomSpacer),
    initialPlaceholderCount: Int = 8,
    continuationPlaceholderCount: Int = 3,
    emptyItemsText: String = "",
    filterContentType: ContentType = ContentType.All,
    itemsPageProvider: (suspend (String?) -> Result<Innertube.ItemsPage<T>?>?)? = null,
    loadedItemsState: MutableState<List<T>>? = null,
    searchQuery: String? = null,
    showEmptyMessage: (String) -> Unit = { Toaster.i(it) },
    searchTrackRows: OnlineSearchTrackRows? = null,
    collectAllPages: Boolean = false,
) {
    val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(LocalContext.current)
    val forceShimmer = forceLoadingShimmerPreview()

    val lazyListState = key(tag, searchQuery) { rememberLazyListState() }
    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)

    val requestScope = rememberItemsPageScope(isSearch = searchQuery != null)
    val pageState = key(tag, searchQuery, requestScope) {
        persist<Innertube.ItemsPage<T>?>(requestScope.cacheTag(tag))
    }
    val itemsPage by pageState
    val rawItems = itemsPage?.items.orEmpty()
    val awaitingCatalogue = collectAllPages && itemsPage?.continuation != null
    val (visibleItems, waitingForTrackRows) = rememberItemsPageProjection(
        rawItems, filterContentType, parentalControlEnabled, searchTrackRows, requestScope.cacheTag(tag),
    )
    var awaitingFirstPage by remember(tag, searchQuery, requestScope, filterContentType) { mutableStateOf(itemsPage == null) }
    val loadState = rememberItemsPageLoad(
        tag, searchQuery, pageState, requestScope, itemsPageProvider, isOnline, forceShimmer, waitingForTrackRows,
    ) {
        val layout = lazyListState.layoutInfo
        val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
        collectAllPages || (layout.totalItemsCount > 0 && lastVisible >= 0 && lastVisible >= layout.totalItemsCount - 20)
    }

    LaunchedEffect(lazyListState, itemsPage != null) {
        if (itemsPage != null && awaitingFirstPage) {
            lazyListState.scrollToItem(0)
            awaitingFirstPage = false
        }
    }

    LaunchedEffect(rawItems, loadedItemsState, awaitingCatalogue) {
        loadedItemsState?.value = rawItems.takeUnless { awaitingCatalogue }.orEmpty()
    }

    val resultOpacity = rememberSearchResultOpacity(searchQuery == null || (itemsPage != null && !forceShimmer))
    SearchEmptyFeedback(
        query = searchQuery.orEmpty(),
        empty = itemsPage != null && itemsPage?.continuation == null && visibleItems.isEmpty(),
        loading = forceShimmer || loadState.initialPending || loadState.loadingMore || waitingForTrackRows,
        showMessage = showEmptyMessage,
    )
    Box(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
    ) {
        LazyColumn(
            state = lazyListState,
            contentPadding = contentPadding,
            modifier = modifier
                .fillMaxSize()
        ) {
            item(
                key = "header",
                contentType = "header",
            ) {
                Column {
                    headerContent(null)
                }
            }

            if (itemsPage == null) {
                if (forceShimmer || (isOnline && loadState.initialPending)) {
                    items(initialPlaceholderCount, key = { "loading_$it" }) {
                        itemPlaceholderContent(null)
                    }
                } else {
                    item(key = "loading_status") {
                        if (isOnline && itemsPageProvider != null) {
                            ItemsPageRetry { loadState.initialRetry++ }
                        } else if (isOnline) {
                            SearchNoResults(
                                text = stringResource(R.string.common_load_failed),
                                fillRemainingViewport = true,
                            )
                        } else {
                            OfflineContent(Modifier.fillMaxWidth())
                        }
                    }
                }
                return@LazyColumn
            }

            if (awaitingCatalogue) {
                when {
                    forceShimmer || isOnline && !loadState.continuationFailed -> {
                        item(key = "catalogue_loading_count") {
                            Text(
                                pluralStringResource(R.plurals.catalogue_loading_count, rawItems.size, rawItems.size),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        items(initialPlaceholderCount, key = { "loading_catalogue_$it" }) {
                            itemPlaceholderContent(null)
                        }
                    }
                    !isOnline -> item(key = "catalogue_offline") {
                        OfflineContent(Modifier.fillMaxWidth())
                    }
                    else -> item(key = "catalogue_retry") {
                        ItemsPageRetry {
                            loadState.continuationFailed = false
                            loadState.continuationRetry++
                        }
                    }
                }
                return@LazyColumn
            }

            items(
                visibleItems,
                key = { item -> "${item::class.simpleName}_${item.key.ifEmpty { System.identityHashCode(item) }}" },
            ) { item ->
                if (forceShimmer) itemPlaceholderContent(item)
                else SearchResultContent(resultOpacity, if (searchQuery == null) Modifier else Modifier.animateItem(fadeInSpec = null)) { itemContent(item) }
            }

            if (waitingForTrackRows && visibleItems.isEmpty()) {
                items(initialPlaceholderCount, key = { "loading_tracks_$it" }, contentType = { "placeholder" }) {
                    itemPlaceholderContent(null)
                }
            } else if (itemsPage != null && visibleItems.isEmpty() && itemsPage?.continuation == null) {
                item {
                    if (searchQuery == null) {
                        SearchNoResults(
                            text = emptyItemsText.ifEmpty { stringResource(R.string.search_items_empty_message) },
                            fillRemainingViewport = true,
                        )
                    } else {
                        SearchEmptySpace(fillRemainingViewport = true)
                    }
                }
            }

            if (itemsPage?.continuation != null && (forceShimmer || loadState.loadingMore)) {
                val count = if (visibleItems.isEmpty()) initialPlaceholderCount else continuationPlaceholderCount
                items(count, key = { "loading_more_$it" }, contentType = { "placeholder" }) { itemPlaceholderContent(null) }
            } else if (itemsPage?.continuation != null && loadState.continuationFailed && isOnline) {
                item(key = "continuation_retry") {
                    ItemsPageRetry {
                        loadState.continuationFailed = false
                        loadState.continuationRetry++
                    }
                }
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)
    }
}

/** Chrome clearance is supplied by the page host and shared by loading and loaded content. */
@ExperimentalAnimationApi
@Composable
internal fun <T : Innertube.Item> ItemsGridPage(
    tag: String,
    headerContent: @Composable (textButton: (@Composable () -> Unit)?) -> Unit,
    itemContent: @Composable LazyGridItemScope.(T) -> Unit,
    itemPlaceholderContent: @Composable (T?) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(bottom = Dimensions.bottomSpacer),
    initialPlaceholderCount: Int = 8,
    continuationPlaceholderCount: Int = 6,
    emptyItemsText: String = "",
    filterContentType: ContentType = ContentType.All,
    itemsPageProvider: (suspend (String?) -> Result<Innertube.ItemsPage<T>?>?)? = null,
    thumbnailSizeDp: Dp,
    loadedItemsState: MutableState<List<T>>? = null,
    searchQuery: String? = null,
    showEmptyMessage: (String) -> Unit = { Toaster.i(it) },
    searchTrackRows: OnlineSearchTrackRows? = null,
) {
    val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(LocalContext.current)
    val forceShimmer = forceLoadingShimmerPreview()

    val lazyGridState = key(tag, searchQuery) { rememberLazyGridState() }
    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)

    val requestScope = rememberItemsPageScope(isSearch = searchQuery != null)
    val pageState = key(tag, searchQuery, requestScope) {
        persist<Innertube.ItemsPage<T>?>(requestScope.cacheTag(tag))
    }
    val itemsPage by pageState
    val rawItems = itemsPage?.items.orEmpty()
    val (visibleItems, waitingForTrackRows) = rememberItemsPageProjection(
        rawItems, filterContentType, parentalControlEnabled, searchTrackRows, requestScope.cacheTag(tag),
    )
    var awaitingFirstPage by remember(tag, searchQuery, requestScope, filterContentType) { mutableStateOf(itemsPage == null) }
    val loadState = rememberItemsPageLoad(
        tag, searchQuery, pageState, requestScope, itemsPageProvider, isOnline, forceShimmer, waitingForTrackRows,
    ) {
        val layout = lazyGridState.layoutInfo
        val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
        layout.totalItemsCount > 0 && lastVisible >= 0 && lastVisible >= layout.totalItemsCount - 20
    }

    LaunchedEffect(lazyGridState, itemsPage != null) {
        if (itemsPage != null && awaitingFirstPage) {
            lazyGridState.scrollToItem(0)
            awaitingFirstPage = false
        }
    }

    LaunchedEffect(rawItems, loadedItemsState) {
        loadedItemsState?.value = rawItems
    }

    val resultOpacity = rememberSearchResultOpacity(searchQuery == null || (itemsPage != null && !forceShimmer))
    SearchEmptyFeedback(
        query = searchQuery.orEmpty(),
        empty = itemsPage != null && itemsPage?.continuation == null && visibleItems.isEmpty(),
        loading = forceShimmer || loadState.initialPending || loadState.loadingMore || waitingForTrackRows,
        showMessage = showEmptyMessage,
    )
    Box(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
    ) {
        LazyVerticalGrid(
            state = lazyGridState,
            columns = GridCells.Adaptive(thumbnailSizeDp),
            contentPadding = contentPadding,
            modifier = modifier
                .background(colorPalette().background0)
                .fillMaxSize()
        ) {
            item(
                key = "header",
                contentType = 0,
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Column {
                    headerContent(null)
                }
            }

            if (itemsPage == null) {
                if (forceShimmer || (isOnline && loadState.initialPending)) {
                    items(initialPlaceholderCount, key = { "loading_$it" }) {
                        itemPlaceholderContent(null)
                    }
                } else {
                    item(key = "loading_status", span = { GridItemSpan(maxLineSpan) }) {
                        if (isOnline && itemsPageProvider != null) {
                            ItemsPageRetry { loadState.initialRetry++ }
                        } else if (isOnline) {
                            SearchNoResults(
                                text = stringResource(R.string.common_load_failed),
                                fillRemainingViewport = true,
                            )
                        } else {
                            OfflineContent(Modifier.fillMaxWidth())
                        }
                    }
                }
                return@LazyVerticalGrid
            }

            items(
                visibleItems,
                key = { item -> "${item::class.simpleName}_${item.key.ifEmpty { System.identityHashCode(item) }}" },
            ) { item ->
                if (forceShimmer) itemPlaceholderContent(item)
                else SearchResultContent(resultOpacity, if (searchQuery == null) Modifier else Modifier.animateItem(fadeInSpec = null)) { itemContent(item) }
            }

            if (waitingForTrackRows && visibleItems.isEmpty()) {
                items(initialPlaceholderCount, key = { "loading_tracks_$it" }, contentType = { "placeholder" }) {
                    itemPlaceholderContent(null)
                }
            } else if (itemsPage != null && visibleItems.isEmpty() && itemsPage?.continuation == null) {
                item(
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    if (searchQuery == null) {
                        SearchNoResults(
                            text = emptyItemsText.ifEmpty { stringResource(R.string.search_items_empty_message) },
                            fillRemainingViewport = true,
                        )
                    } else {
                        SearchEmptySpace(fillRemainingViewport = true)
                    }
                }
            }

            if (itemsPage?.continuation != null && (forceShimmer || loadState.loadingMore)) {
                val count = if (visibleItems.isEmpty()) initialPlaceholderCount else continuationPlaceholderCount
                items(count, key = { "loading_more_$it" }, contentType = { "placeholder" }) { itemPlaceholderContent(null) }
            } else if (itemsPage?.continuation != null && loadState.continuationFailed && isOnline) {
                item(key = "continuation_retry", span = { GridItemSpan(maxLineSpan) }) {
                    ItemsPageRetry {
                        loadState.continuationFailed = false
                        loadState.continuationRetry++
                    }
                }
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyGridState = lazyGridState)
    }
}
