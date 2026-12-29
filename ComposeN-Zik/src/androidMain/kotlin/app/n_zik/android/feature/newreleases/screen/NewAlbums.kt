package app.n_zik.android.feature.newreleases.screen

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.design.collection.CollectionPageStatus
import app.n_zik.android.design.loading.OfflineContent
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.header.HeaderWithIcon
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.albumGridPlaceholders
import app.n_zik.android.design.items.clipMediaItem
import app.n_zik.android.feature.mood.screen.retainLastDiscoveryResult
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.styling.center
import app.n_zik.android.design.styling.secondary
import app.n_zik.android.data.settings.showSearchTabKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.newReleaseCatalogue

@ExperimentalTextApi
@UnstableApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun NewAlbums(
    navController: NavController
) {
    NewReleaseAlbumGrid(
        navController = navController,
        tag = "newreleases/albums/pageResult",
        title = R.string.recommendations_new_albums_title,
        followedOnly = false,
        fetch = { Innertube.newReleaseCatalogue() },
    ) { page -> remember(page) { page?.newReleaseAlbums?.distinctBy { it.key } } }
}

@ExperimentalTextApi
@UnstableApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
internal fun <T> NewReleaseAlbumGrid(
    navController: NavController,
    tag: String,
    title: Int,
    followedOnly: Boolean,
    fetch: suspend () -> Result<T>,
    albumsFor: @Composable (T?) -> List<Innertube.AlbumItem>?,
) {
    val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(LocalContext.current)
    val discoverPage = rememberReleasePage(tag, isOnline, fetch)
    val forceShimmer = forceLoadingShimmerPreview()

    val thumbnailSizeDp = Dimensions.thumbnails.album + 24.dp

    val showSearchTab by rememberPreference(showSearchTabKey, false)

    val lazyGridState = rememberLazyGridState()

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    Column(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
    ) {

        val page = discoverPage?.getOrNull()
        if (page == null && (!isOnline || discoverPage?.isFailure == true)) {
            CollectionPageStatus {
                if (isOnline) {
                    BasicText(stringResource(R.string.common_load_failed), style = typography().s.secondary)
                } else {
                    OfflineContent(Modifier.fillMaxSize())
                }
            }
        } else {
            val resolvedAlbums = albumsFor(page)
            val albums = resolvedAlbums.orEmpty()
            val albumKeys = remember(albums) { albums.map { it.key } }
            val bookmarkStatesMap by remember(albumKeys) {
                BookmarkStateManager.getAlbumBookmarkStates(albumKeys)
            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

            val loadingGrid = forceShimmer || resolvedAlbums == null
            val rowFade = rememberShimmerRows(loadingGrid, count = 0)
            LazyVerticalGrid(
                contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
                state = lazyGridState,
                columns = GridCells.Adaptive(Dimensions.thumbnails.album + 24.dp),
                modifier = Modifier
                    .background(colorPalette().background0)
            ) {
                item(
                    key = "header",
                    contentType = 0,
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    HeaderWithIcon(
                        title = stringResource(title),
                        iconId = R.drawable.search,
                        enabled = true,
                        showIcon = !showSearchTab,
                        modifier = Modifier,
                        onClick = {}
                    )

                }

                if (loadingGrid) {
                    albumGridPlaceholders(rowFade, resolvedAlbums, thumbnailSizeDp)
                } else if (albums.isEmpty() && followedOnly) {
                    item(
                        key = "noAlbums",
                        contentType = 0,
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        BasicText(
                            text = stringResource(R.string.recommendations_followed_artists_no_new_releases),
                            style = typography().s.secondary.center,
                            modifier = rowFade.modifier(0).padding(all = 16.dp)
                        )
                    }
                } else if (albums.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        BasicText(stringResource(R.string.common_empty_items), style = typography().s.secondary, modifier = rowFade.modifier(0))
                    }
                } else items(
                    items = albums,
                    key = { it.key }) {
                    AlbumItem(
                        album = it,
                        thumbnailSizeDp = thumbnailSizeDp,
                        alternative = true,
                        bookmarkState = bookmarkStatesMap[it.key],
                        observeBookmarkState = false,
                        modifier = rowFade.modifier(0).clipMediaItem().clickable(onClick = {
                            navController.navigate(route = "${NavRoutes.album.name}/${it.key}")
                        }),
                        disableScrollingText = disableScrollingText
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> rememberReleasePage(tag: String, isOnline: Boolean, fetch: suspend () -> Result<T>): Result<T>? {
    val generation = Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA).value
    var discoverPage by key(generation) {
        persist<Result<T>>("$tag/$generation")
    }
    LaunchedEffect(generation, isOnline) {
        if (isOnline) {
            if (discoverPage?.isFailure == true) discoverPage = null
            val result = withContext(NzikDispatchers.DATA) { fetch() }
            if (generation != Innertube.browseSessionGeneration.value) return@LaunchedEffect
            discoverPage = retainLastDiscoveryResult(discoverPage, result)
        }
    }
    return discoverPage
}
