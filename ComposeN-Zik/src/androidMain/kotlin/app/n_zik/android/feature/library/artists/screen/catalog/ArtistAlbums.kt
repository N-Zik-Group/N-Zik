@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.library.artists.screen.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.design.pullrefresh.AppPullToRefreshBox
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.albumGridPlaceholders
import app.n_zik.android.feature.search.components.paging.rememberItemsPageScope
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.px
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.BrowseEndpoint
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.utils.completed

@ExperimentalMaterial3Api
@Composable
fun ArtistAlbums(
    navController: NavController,
    browseId: String,
    params: String?,
    miniplayer: @Composable () -> Unit
) {
    val lazyGridState = rememberLazyGridState()
    val context = LocalContext.current
    val browseScope = rememberItemsPageScope(isSearch = false)
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    var isLoading by remember(browseId, params, browseScope) { mutableStateOf(true) }
    var loadFailed by remember(browseId, params, browseScope) { mutableStateOf(false) }
    var isRefreshing by remember(browseId, params, browseScope) { mutableStateOf(false) }
    var refreshRequest by remember(browseId, params, browseScope) { mutableStateOf(0) }
    val thumbnailSizeDp = Dimensions.thumbnails.album + 24.dp
    val thumbnailSizePx = thumbnailSizeDp.px

    var page by remember(browseId, params, browseScope) { mutableStateOf<ArtistItemsPage?>(null) }
    LaunchedEffect(browseId, params, refreshRequest, browseScope) {
        try {
            val pending = page?.takeIf { it.continuation?.let(YtMusic::isArtistItemsCursorCurrent) == true }
            val result = withContext(NzikDispatchers.DATA) {
                val first = pending?.let { Result.success(it) }
                    ?: YtMusic.getArtistItemsPage(BrowseEndpoint(browseId.removePrefix(MODIFIED_PREFIX), params))
                first.completed { browseScope.isCurrent(context) }.getOrNull()
            }
            loadFailed = result == null || result.continuation != null
            if (result != null) page = result
        } finally {
            isLoading = false
            isRefreshing = false
        }
    }

    val forceShimmer = forceLoadingShimmerPreview()
    Skeleton(
        navController = navController,
        miniPlayer = miniplayer,
        topInsetHandledByContent = true,
        navBarContent = {}
    ) {
            AppPullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    isRefreshing = true
                    refreshRequest++
                }
            ) {
                val visibleAlbums = page?.items.orEmpty().filterIsInstance<Innertube.AlbumItem>()
                    .distinctBy(Innertube.AlbumItem::key)
                val isLoadingCatalogue = isLoading || isRefreshing
                val loadingGrid = isLoadingCatalogue && visibleAlbums.isEmpty() || forceShimmer && visibleAlbums.isNotEmpty()
                val rowFade = rememberShimmerRows(loadingGrid, count = 0)
                LazyVerticalGrid(
                    state = lazyGridState,
                    columns = GridCells.Adaptive(Dimensions.thumbnails.album + 24.dp),
                    contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
                    modifier = Modifier.background(colorPalette().background0)
                ) {
                    if (loadingGrid) {
                        albumGridPlaceholders(rowFade, visibleAlbums.takeUnless { isLoadingCatalogue }, thumbnailSizeDp)
                    } else if (visibleAlbums.isEmpty()) {
                        item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
                            BasicText(
                                text = stringResource(if (loadFailed) R.string.common_load_failed else R.string.common_empty_items),
                                style = typography().s.secondary,
                                modifier = rowFade.modifier(0).padding(16.dp),
                            )
                        }
                    }
                    if (!forceShimmer && visibleAlbums.isNotEmpty()) items(
                        items = visibleAlbums,
                        key = Innertube.AlbumItem::key
                    ) {
                        AlbumItem(
                            album = it,
                            thumbnailSizePx = thumbnailSizePx,
                            thumbnailSizeDp = thumbnailSizeDp,
                            alternative = true,
                            modifier = rowFade.modifier(0).clip(uiRoundnessShape()).combinedClickable(
                                onClick = {
                                    NavRoutes.album.navigateHere(navController, it.key)
                                },
                                onLongClick = {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                    menuState.display {
                                        OnlineAlbumItemMenu(
                                            navController = navController,
                                            album = it
                                        ).MenuComponent()
                                    }
                                }
                            ),
                            disableScrollingText = disableScrollingText
                        )
                    }
                    if (!isLoadingCatalogue && loadFailed && visibleAlbums.isNotEmpty()) {
                        item(key = "more_status", span = { GridItemSpan(maxLineSpan) }) {
                            BasicText(
                                text = stringResource(R.string.common_load_failed),
                                style = typography().s.secondary,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            }
    }

}
