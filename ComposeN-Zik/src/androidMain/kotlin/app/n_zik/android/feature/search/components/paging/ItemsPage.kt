package app.n_zik.android.feature.search.components.paging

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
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
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.design.collection.CollectionRetryStatus
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.OfflineContent
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.core.media.options.ContentType
import app.n_zik.android.app.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.rememberPreference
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
private fun ItemsPageRetry(modifier: Modifier, onRetry: () -> Unit) {
    Box(modifier) {
        CollectionRetryStatus(
            message = stringResource(R.string.common_load_failed),
            onRetry = onRetry,
        )
    }
}

private fun nearPageEnd(total: Int, lastVisible: Int): Boolean =
    total > 0 && lastVisible >= 0 && lastVisible >= total - 20

private fun pageItemKey(forceShimmer: Boolean, index: Int, item: Innertube.Item): String =
    if (forceShimmer) "preview:$index"
    else "${item::class.simpleName}_${item.key.ifEmpty { System.identityHashCode(item) }}"

private fun ItemsPageLoadState.retryContinuation() {
    continuationFailed = false
    continuationRetry++
}

@Composable
private fun ItemsPageLoadState.InitialStatus(
    online: Boolean,
    hasProvider: Boolean,
    rowFade: ShimmerRows,
    visibleCount: Int,
) {
    when {
        !online -> OfflineContent(rowFade.modifier(0).fillMaxWidth())
        hasProvider -> ItemsPageRetry(rowFade.modifier(visibleCount)) { initialRetry++ }
        else -> SearchNoResults(
            modifier = rowFade.modifier(0),
            text = stringResource(R.string.common_load_failed),
            fillRemainingViewport = true,
        )
    }
}

private fun ItemsPageLoadState.pendingRows(
    page: Innertube.ItemsPage<*>?,
    isOnline: Boolean,
    awaitingCatalogue: Boolean,
    waitingForFirstRow: Boolean,
): Boolean = when {
    page == null -> isOnline && initialPending
    awaitingCatalogue -> isOnline && !continuationFailed
    else -> waitingForFirstRow || page.continuation != null && loadingMore
}

@Composable
private fun ItemsPageLoadState.rememberPageRows(
    page: Innertube.ItemsPage<*>?,
    visibleCount: Int,
    waitingForTrackRows: Boolean,
    isOnline: Boolean,
    forceShimmer: Boolean,
    searchQuery: String?,
    showEmptyMessage: (String) -> Unit,
    awaitingCatalogue: Boolean = false,
): ShimmerRows {
    val pending = forceShimmer || pendingRows(
        page, isOnline, awaitingCatalogue, waitingForFirstRow = waitingForTrackRows && visibleCount == 0,
    )
    val rows = rememberShimmerRows(pending, if (forceShimmer || awaitingCatalogue) 0 else visibleCount)
    SearchEmptyFeedback(
        query = searchQuery.orEmpty(),
        empty = page != null && page.continuation == null && visibleCount == 0,
        loading = forceShimmer || initialPending || loadingMore || waitingForTrackRows,
        showMessage = showEmptyMessage,
    )
    return rows
}

private data class PageContent<T : Innertube.Item>(
    val visibleItems: List<T>,
    val rowFade: ShimmerRows,
    val loadState: ItemsPageLoadState,
    val forceShimmer: Boolean,
    val isOnline: Boolean,
    val page: Innertube.ItemsPage<T>?,
    val waitingForTrackRows: Boolean,
    val awaitingCatalogue: Boolean,
) {
    val initial get() = page == null
    val loadingInitial get() = forceShimmer || (isOnline && loadState.initialPending)
    val waitingForFirstRow get() = waitingForTrackRows && visibleItems.isEmpty()
    val empty get() = !initial && visibleItems.isEmpty() && page?.continuation == null
    val showContinuation get() = !waitingForFirstRow && page?.continuation != null && (forceShimmer || loadState.loadingMore)
    val offerRetry get() = page?.continuation != null && loadState.continuationFailed && isOnline
}

@Composable
private fun <T : Innertube.Item> rememberPageContent(
    tag: String,
    searchQuery: String?,
    filterContentType: ContentType,
    itemsPageProvider: (suspend (String?) -> Result<Innertube.ItemsPage<T>?>?)?,
    loadedItemsState: MutableState<List<T>>?,
    searchTrackRows: OnlineSearchTrackRows?,
    showEmptyMessage: (String) -> Unit,
    collectAllPages: Boolean,
    scrollState: Any,
    scrollToStart: suspend () -> Unit,
    isNearEnd: () -> Boolean,
): PageContent<T> {
    val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(LocalContext.current)
    val forceShimmer = forceLoadingShimmerPreview()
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
        isNearEnd = isNearEnd,
    )

    LaunchedEffect(scrollState, itemsPage != null) {
        if (itemsPage != null && awaitingFirstPage) {
            scrollToStart()
            awaitingFirstPage = false
        }
    }

    LaunchedEffect(rawItems, loadedItemsState, awaitingCatalogue) {
        loadedItemsState?.value = rawItems.takeUnless { awaitingCatalogue }.orEmpty()
    }

    val rowFade = loadState.rememberPageRows(
        itemsPage, visibleItems.size, waitingForTrackRows, isOnline, forceShimmer, searchQuery, showEmptyMessage,
        awaitingCatalogue = awaitingCatalogue,
    )
    return PageContent(visibleItems, rowFade, loadState, forceShimmer, isOnline, itemsPage, waitingForTrackRows, awaitingCatalogue)
}

private fun LazyListScope.continuationRows(
    page: PageContent<*>,
    initialPlaceholderCount: Int,
    continuationPlaceholderCount: Int,
    placeholder: @Composable () -> Unit,
) {
    val (visibleItems, rowFade, loadState) = page
    if (page.showContinuation) {
        val count = if (visibleItems.isEmpty()) initialPlaceholderCount else continuationPlaceholderCount
        items(count, key = { "loading_more_$it" }, contentType = { "placeholder" }) {
            LazyShimmer(rowFade) { placeholder() }
        }
    } else if (page.offerRetry) {
        item(key = "continuation_retry", contentType = "continuation_retry") {
            ItemsPageRetry(rowFade.modifier(visibleItems.size), loadState::retryContinuation)
        }
    }
}

private fun LazyListScope.awaitingCatalogueRows(
    page: PageContent<*>,
    initialPlaceholderCount: Int,
    placeholder: @Composable () -> Unit,
) {
    val (visibleItems, rowFade, loadState, forceShimmer, isOnline) = page
    val rawCount = page.page?.items.orEmpty().size
    when {
        forceShimmer || isOnline && !loadState.continuationFailed -> {
            item(key = "catalogue_loading_count", contentType = "catalogue_loading_count") {
                Text(
                    pluralStringResource(R.plurals.catalogue_loading_count, rawCount, rawCount),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(initialPlaceholderCount, key = { "loading_$it" }, contentType = { "placeholder" }) {
                LazyShimmer(rowFade) { placeholder() }
            }
        }
        !isOnline -> item(key = "catalogue_offline", contentType = "catalogue_offline") {
            OfflineContent(rowFade.modifier(0).fillMaxWidth())
        }
        else -> item(key = "catalogue_retry", contentType = "catalogue_retry") {
            ItemsPageRetry(rowFade.modifier(visibleItems.size), loadState::retryContinuation)
        }
    }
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
    val lazyListState = key(tag, searchQuery) { rememberLazyListState() }
    val page = rememberPageContent(
        tag, searchQuery, filterContentType, itemsPageProvider, loadedItemsState, searchTrackRows,
        showEmptyMessage, collectAllPages, lazyListState,
        scrollToStart = { lazyListState.scrollToItem(0) },
    ) {
        val layout = lazyListState.layoutInfo
        val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
        collectAllPages || nearPageEnd(layout.totalItemsCount, lastVisible)
    }
    val (visibleItems, rowFade, loadState, forceShimmer, isOnline) = page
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

            if (page.initial) {
                if (page.loadingInitial) {
                    items(initialPlaceholderCount, key = { "loading_$it" }, contentType = { "placeholder" }) {
                        LazyShimmer(rowFade) { itemPlaceholderContent(null) }
                    }
                } else {
                    item(key = "loading_status", contentType = "loading_status") {
                        loadState.InitialStatus(isOnline, itemsPageProvider != null, rowFade, visibleItems.size)
                    }
                }
                return@LazyColumn
            }

            if (page.awaitingCatalogue) {
                awaitingCatalogueRows(page, initialPlaceholderCount) { itemPlaceholderContent(null) }
                return@LazyColumn
            }

            itemsIndexed(
                visibleItems,
                key = { index, item -> pageItemKey(forceShimmer, index, item) },
                contentType = { _, item -> item::class },
            ) { index, item ->
                if (forceShimmer) LazyShimmer(rowFade) { itemPlaceholderContent(item) }
                else {
                    val placement = if (searchQuery == null) Modifier else Modifier.animateItem(fadeInSpec = null)
                    Box(placement.then(rowFade.modifier(index))) { this@itemsIndexed.itemContent(item) }
                }
            }

            if (page.waitingForFirstRow) {
                items(initialPlaceholderCount, key = { "loading_$it" }, contentType = { "placeholder" }) {
                    LazyShimmer(rowFade) { itemPlaceholderContent(null) }
                }
            } else if (page.empty) {
                item(key = "empty", contentType = "empty") {
                    EmptyPageResults(searchQuery, emptyItemsText, rowFade.modifier(0))
                }
            }

            continuationRows(page, initialPlaceholderCount, continuationPlaceholderCount) { itemPlaceholderContent(null) }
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
    val lazyGridState = key(tag, searchQuery) { rememberLazyGridState() }
    val page = rememberPageContent(
        tag, searchQuery, filterContentType, itemsPageProvider, loadedItemsState, searchTrackRows,
        showEmptyMessage, false, lazyGridState,
        scrollToStart = { lazyGridState.scrollToItem(0) },
    ) {
        val layout = lazyGridState.layoutInfo
        val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
        nearPageEnd(layout.totalItemsCount, lastVisible)
    }
    val (visibleItems, rowFade, loadState, forceShimmer, isOnline) = page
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

            if (page.initial) {
                if (page.loadingInitial) {
                    items(initialPlaceholderCount, key = { "loading_$it" }, contentType = { "placeholder" }) {
                        LazyShimmer(rowFade) { itemPlaceholderContent(null) }
                    }
                } else {
                    item(key = "loading_status", contentType = "loading_status", span = { GridItemSpan(maxLineSpan) }) {
                        loadState.InitialStatus(isOnline, itemsPageProvider != null, rowFade, visibleItems.size)
                    }
                }
                return@LazyVerticalGrid
            }

            itemsIndexed(
                visibleItems,
                key = { index, item -> pageItemKey(forceShimmer, index, item) },
                contentType = { _, item -> item::class },
            ) { index, item ->
                if (forceShimmer) LazyShimmer(rowFade) { itemPlaceholderContent(item) }
                else {
                    val placement = if (searchQuery == null) Modifier else Modifier.animateItem(fadeInSpec = null)
                    Box(placement.then(rowFade.modifier(index))) { this@itemsIndexed.itemContent(item) }
                }
            }

            if (page.waitingForFirstRow) {
                items(initialPlaceholderCount, key = { "loading_$it" }, contentType = { "placeholder" }) {
                    LazyShimmer(rowFade) { itemPlaceholderContent(null) }
                }
            } else if (page.empty) {
                item(
                    key = "empty",
                    contentType = "empty",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    EmptyPageResults(searchQuery, emptyItemsText, rowFade.modifier(0))
                }
            }

            if (page.showContinuation) {
                val count = if (visibleItems.isEmpty()) initialPlaceholderCount else continuationPlaceholderCount
                items(count, key = { "loading_more_$it" }, contentType = { "placeholder" }) {
                    LazyShimmer(rowFade) { itemPlaceholderContent(null) }
                }
            } else if (page.offerRetry) {
                item(key = "continuation_retry", contentType = "continuation_retry", span = { GridItemSpan(maxLineSpan) }) {
                    ItemsPageRetry(rowFade.modifier(visibleItems.size), loadState::retryContinuation)
                }
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyGridState = lazyGridState)
    }
}

@Composable
private fun EmptyPageResults(searchQuery: String?, emptyItemsText: String, modifier: Modifier) {
    if (searchQuery == null) {
        SearchNoResults(
            modifier = modifier,
            text = emptyItemsText.ifEmpty { stringResource(R.string.search_items_empty_message) },
            fillRemainingViewport = true,
        )
    } else {
        SearchEmptySpace(fillRemainingViewport = true)
    }
}
