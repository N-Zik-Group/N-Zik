@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.library.artists.screen.catalog

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.design.pullrefresh.AppPullToRefreshBox
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.items.PlaylistItemPlaceholder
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
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.models.renderers.getContinuation
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.utils.completed

@OptIn(UnstableApi::class)
@ExperimentalMaterial3Api
@Composable
fun ArtistPlaylists(
    navController: NavController,
    browseId: String,
    params: String?,
    miniPlayer: @Composable () -> Unit
) {
    val lazyGridState = rememberLazyGridState()
    val context = LocalContext.current
    val browseScope = rememberItemsPageScope(isSearch = false)

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    var isLoading by remember(browseId, params, browseScope) { mutableStateOf(true) }
    var loadFailed by remember(browseId, params, browseScope) { mutableStateOf(false) }
    var isRefreshing by remember(browseId, params, browseScope) { mutableStateOf(false) }
    val thumbnailSizeDp = Dimensions.thumbnails.album + 24.dp
    val thumbnailSizePx = thumbnailSizeDp.px

    var page by remember(browseId, params, browseScope) { mutableStateOf<ArtistItemsPage?>(null) }
    var refreshRequest by remember(browseId, params, browseScope) { mutableStateOf(0) }

    suspend fun fetchPlaylists() {
        val pending = page?.takeIf { it.continuation?.let(YtMusic::isArtistItemsCursorCurrent) == true }
        val result = withContext(NzikDispatchers.DATA) {
            val first = runCatching { pending ?: getArtistPlaylistsPage(browseId, params) }
                .onFailure { if (it is CancellationException) throw it }
            first.completed { browseScope.isCurrent(context) }
        }
        loadFailed = result.isFailure
        result.fold(
            onSuccess = { loaded ->
                loadFailed = loaded.continuation != null
                page = loaded
            },
            onFailure = {
                if (it is CancellationException) throw it
                Timber.tag("ArtistPlaylists").e(it, "Artist playlists could not be loaded")
                Toaster.e(R.string.common_error_unknown)
            },
        )
    }

    LaunchedEffect(browseId, params, refreshRequest, browseScope) {
        try {
            fetchPlaylists()
        } finally {
            isLoading = false
            isRefreshing = false
        }
    }

    val forceShimmer = forceLoadingShimmerPreview()
    Skeleton(
        navController = navController,
        miniPlayer = miniPlayer,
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
                val visiblePlaylists = page?.items.orEmpty().filterIsInstance<Innertube.PlaylistItem>()
                    .distinctBy(Innertube.PlaylistItem::key)
                val isLoadingCatalogue = isLoading || isRefreshing
                val rowFade = rememberShimmerRows(isLoadingCatalogue && visiblePlaylists.isEmpty(), count = 0)
                LazyVerticalGrid(
                    state = lazyGridState,
                    columns = GridCells.Adaptive(thumbnailSizeDp),
                    contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
                    modifier = Modifier.background(colorPalette().background0)
                ) {
                    if (isLoadingCatalogue && visiblePlaylists.isEmpty()) {
                        items(8, key = { "artist-playlist-loading-$it" }) {
                            LazyShimmer(rowFade) {
                                PlaylistItemPlaceholder(
                                    thumbnailSizeDp,
                                    alternative = true,
                                    showChannel = false,
                                )
                            }
                        }
                    } else if (visiblePlaylists.isEmpty()) {
                        item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
                            BasicText(
                                text = stringResource(if (loadFailed) R.string.common_load_failed else R.string.common_empty_items),
                                style = typography().s.secondary,
                                modifier = rowFade.modifier(0).padding(16.dp),
                            )
                        }
                    } else items(
                        items = visiblePlaylists,
                        key = Innertube.PlaylistItem::key
                    ) { playlist ->
                        if (forceShimmer) {
                            val channel = playlist.channel?.name
                            PlaylistItemPlaceholder(
                                thumbnailSizeDp,
                                alternative = true,
                                showChannel = channel != null,
                                title = playlist.title?.let(::cleanPrefix),
                                channel = channel,
                            )
                        } else {
                            PlaylistItem(
                                playlist = playlist,
                                thumbnailSizePx = thumbnailSizePx,
                                thumbnailSizeDp = thumbnailSizeDp,
                                alternative = true,
                                disableScrollingText = disableScrollingText,
                                modifier = rowFade.modifier(0).clip(uiRoundnessShape()).clickable {
                                    NavRoutes.playlist.navigateHere(navController, playlist.key)
                                }
                            )
                        }
                    }
                    if (!isLoadingCatalogue && loadFailed && visiblePlaylists.isNotEmpty()) {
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

private suspend fun getArtistPlaylistsPage(browseId: String, params: String?): ArtistItemsPage =
    YtMusic.loadArtistCatalogue { browse -> parseArtistPlaylistsPage(browseId, params, browse) }

private suspend fun parseArtistPlaylistsPage(
    browseId: String,
    params: String?,
    browse: suspend (String?, String?) -> BrowseResponse,
): ArtistItemsPage {
    val initialId = browseId.removePrefix(MODIFIED_PREFIX)
    val initialParams = params?.takeIf(String::isNotBlank)
    var response = browse(initialId, initialParams)
    var selected = response.artistPlaylistSection()
    if (selected == null) {
        val tab = response.contents?.singleColumnBrowseResultsRenderer?.tabs.orEmpty()
            .firstNotNullOfOrNull { it.tabRenderer?.endpoint?.browseEndpoint }
        if (tab != null) {
            response = browse(tab.browseId ?: initialId, tab.params)
            selected = response.artistPlaylistSection(initialParams)
        }
    }
    val (section, sectionContent) = checkNotNull(selected) { "Missing artist playlist section" }
    val gridRenderer = sectionContent.gridRenderer
    val carouselRenderer = sectionContent.musicCarouselShelfRenderer
    val shelfRenderer = sectionContent.musicShelfRenderer
    val playlistShelfRenderer = sectionContent.musicPlaylistShelfRenderer

    val fetched = when {
        gridRenderer != null -> {
            (gridRenderer.items ?: emptyList())
                .mapNotNull { it.musicTwoRowItemRenderer }
                .mapNotNull { ArtistItemsPage.fromMusicTwoRowItemRenderer(it) as? Innertube.PlaylistItem }
        }

        carouselRenderer != null -> {
            carouselRenderer.contents
                .mapNotNull { it.musicTwoRowItemRenderer }
                .mapNotNull { ArtistItemsPage.fromMusicTwoRowItemRenderer(it) as? Innertube.PlaylistItem }
                .filter { it.info?.endpoint?.browseId != null }
        }

        shelfRenderer != null || playlistShelfRenderer != null -> {
            (shelfRenderer?.contents ?: playlistShelfRenderer?.contents).orEmpty().mapNotNull { row ->
                val renderer = row.musicResponsiveListItemRenderer ?: return@mapNotNull null
                val endpoint = renderer.navigationEndpoint?.browseEndpoint ?: return@mapNotNull null
                if (endpoint.browseId == null) return@mapNotNull null
                Innertube.PlaylistItem(
                    info = Innertube.Info(
                        renderer.flexColumns.firstOrNull()?.musicResponsiveListItemFlexColumnRenderer?.text
                            ?.runs?.firstOrNull()?.text,
                        endpoint,
                    ),
                    songCount = null,
                    thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
                    channel = null,
                    isEditable = false,
                )
            }
        }

        else -> error("Unrecognized artist playlist section")
    }
    val tokens = artistPlaylistContinuations(section, sectionContent)
    return ArtistItemsPage("", fetched, tokens.firstOrNull(), siblings = tokens.drop(1))
}

private fun BrowseResponse.artistPlaylistSection(
    selectedParams: String? = null,
): Pair<SectionListRenderer, SectionListRenderer.Content>? {
    val sections = contents?.singleColumnBrowseResultsRenderer?.tabs.orEmpty().mapNotNull { tab ->
        tab.tabRenderer?.content?.sectionListRenderer
    } + listOfNotNull(
        contents?.sectionListRenderer,
        contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer,
    )
    return sections.firstNotNullOfOrNull { section ->
        val content = section.contents.orEmpty().find { item ->
            val moreParams = item.musicCarouselShelfRenderer?.header?.musicCarouselShelfBasicHeaderRenderer
                ?.moreContentButton?.buttonRenderer?.navigationEndpoint?.browseEndpoint?.params
            moreParams != null && selectedParams != null && (
                moreParams == selectedParams ||
                    (moreParams.length > 50 && selectedParams.length > 50 &&
                        moreParams.takeLast(50) == selectedParams.takeLast(50))
                )
        } ?: section.contents?.firstOrNull()
        content?.let { section to it }
    }
}

internal fun artistPlaylistContinuations(
    section: SectionListRenderer,
    content: SectionListRenderer.Content,
): List<String> {
    val grid = content.gridRenderer
    val shelf = content.musicShelfRenderer
    val playlistShelf = content.musicPlaylistShelfRenderer
    val tokens = when {
        grid != null -> grid.nextPageTokens()
        shelf != null -> listOfNotNull(ArtistItemsPage.fromMusicShelfRenderer(shelf).continuation)
        playlistShelf != null -> listOfNotNull(
            playlistShelf.continuations?.getContinuation() ?: playlistShelf.contents.orEmpty().asReversed().getContinuation(),
        )
        else -> emptyList()
    }
    if (grid == null && tokens.isNotEmpty()) return tokens
    val catalogueCount = section.contents.orEmpty().count {
        it.gridRenderer != null || it.musicShelfRenderer != null || it.musicPlaylistShelfRenderer != null ||
            it.musicCarouselShelfRenderer != null
    }
    if (catalogueCount != 1) return tokens
    val outer = section.continuations.orEmpty().mapNotNull { it.nextContinuationData?.continuation?.takeIf(String::isNotBlank) }
    return (tokens + outer).distinct()
}
