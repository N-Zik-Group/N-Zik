package app.n_zik.android.feature.search.results.screen

import app.n_zik.android.feature.search.components.paging.ItemsGridPage
import app.n_zik.android.feature.search.components.paging.onlineSearchTrackIds
import app.n_zik.android.feature.search.components.paging.rememberOnlineSearchTrackRows

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.feature.library.artists.menu.OnlineArtistItemMenu
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.player.video.menu.VideoItemMenu
import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewSearchPage
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.feature.library.songs.components.songArtistDisplayLabel
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.core.media.options.ContentType
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.items.ItemArtworkPlaceholder
import app.n_zik.android.design.items.ItemContainer
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.VideoItem
import app.n_zik.android.design.items.VideoItemPlaceholder
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.px
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.data.downloads.utils.startPlaylistRowDownload
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.requests.search.searchPage
import app.n_zik.innertube.requests.search.searchPageContinuation
import app.n_zik.innertube.utils.from

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@Composable
fun OnlineSearchGrid(
    topContentInsetProvider: () -> Dp,
    query: String,
    tabIndex: Int,
    filterContentType: ContentType,
    navController: NavController,
    disableScrollingText: Boolean,
    headerContent: @Composable (textButton: (@Composable () -> Unit)?) -> Unit,
) {
    val thumbnailSizeDp = when (tabIndex) {
        1 -> Dimensions.thumbnails.album + 8.dp
        2 -> 64.dp
        else -> Dimensions.thumbnails.playlist + 8.dp
    }
    val thumbnailSizePx = thumbnailSizeDp.px

    val preview = LocalThemePreview.current != null
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current

    val loadedItems = remember { androidx.compose.runtime.mutableStateOf<List<Innertube.Item>>(emptyList()) }

    val trackIds = remember(loadedItems.value) { loadedItems.value.onlineSearchTrackIds() }
    val searchTrackRows = rememberOnlineSearchTrackRows(trackIds, query)
    val storedRows = searchTrackRows.rows
    val linkedCredits by rememberSongRowArtistCredits(remember(trackIds) { trackIds.toList() })
    val videoKeys = remember(loadedItems.value) {
        loadedItems.value.filterIsInstance<Innertube.VideoItem>().map(Innertube.VideoItem::key)
    }
    val videoLikeStates by remember(videoKeys, preview) {
        if (preview) flowOf(emptyMap()) else LikeStateManager.getLikeStates(videoKeys)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val menuLabel = stringResource(R.string.common_menu_label)

    val itemContent: @Composable LazyGridItemScope.(Innertube.Item) -> Unit = { item ->
        val route = when (item) {
            is Innertube.AlbumItem -> "${NavRoutes.album.name}/${item.key}"
            is Innertube.ArtistItem -> "${NavRoutes.artist.name}/${item.key}"
            is Innertube.PlaylistItem -> onlinePlaylistRoute(item.key)
            else -> null
        }
        val cardActions = if (route == null) Modifier else Modifier
            .clip(uiRoundnessShape())
            .combinedClickable(
                onClick = { navController.navigate(route) },
                onLongClickLabel = menuLabel,
                onLongClick = {
                    menuState.display {
                        when (item) {
                            is Innertube.AlbumItem -> OnlineAlbumItemMenu(navController, item).MenuComponent()
                            is Innertube.ArtistItem -> OnlineArtistItemMenu(navController, item).MenuComponent()
                            is Innertube.PlaylistItem -> OnlinePlaylistItemMenu(navController, item).MenuComponent()
                            else -> Unit
                        }
                    }
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                },
            )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(
                vertical = Dimensions.itemsVerticalPadding,
                horizontal = 0.dp
            ).then(cardActions)
        ) {
            when (item) {
                is Innertube.SongItem -> {
                    SwipeablePlaylistItem(
                        mediaItem = item.asMediaItem,
                        onPlayNext = { binder?.player.playNextFromSwipe(item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch)) },
                        onDownload = { if (!preview) startPlaylistRowDownload(context, item.asMediaItem) },
                        onEnqueue = { binder?.player?.enqueueFromSwipe(item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch)) }
                    ) {
                        SongItem(
                            song = resolveSongDisplayMetadata(item.asSong, storedRows[item.key]),
                            observeStoredMetadata = false,
                            artistCredits = linkedCredits[item.key].orEmpty(),
                            sourceMediaItem = { item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch) },
                            navController = navController,
                            modifier = Modifier,
                            onClick = {
                                binder?.startRadio(item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch), false, item.info?.endpoint)
                            }
                        )
                    }
                }
                is Innertube.VideoItem -> {
                    SwipeablePlaylistItem(
                        mediaItem = item.asMediaItem,
                        onPlayNext = { binder?.player.playNextFromSwipe(item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch)) },
                        onDownload = { Toaster.w(R.string.search_video_download_unsupported_message) },
                        onEnqueue = { binder?.player?.enqueueFromSwipe(item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch)) }
                    ) {
                        val source = remember(item) { item.asMediaItem }
                        val videoSong = resolveSongDisplayMetadata(source.asSong, storedRows[item.key])
                        VideoItem(
                            video = item,
                            likeState = videoLikeStates[item.key],
                            titleOverride = videoSong.cleanTitle(),
                            uploaderOverride = songArtistDisplayLabel(videoSong, linkedCredits[videoSong.id].orEmpty(), source),
                            thumbnailWidthDp = 128.dp,
                            thumbnailHeightDp = 72.dp,
                            modifier = Modifier
                                .background(colorPalette().background0)
                                .clip(uiRoundnessShape()).combinedClickable(
                                    onLongClickLabel = menuLabel,
                                    onLongClick = {
                                        menuState.display {
                                            VideoItemMenu(
                                                navController = navController,
                                                mediaItem = item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch)
                                            ).MenuComponent()
                                        }
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onClick = {
                                        binder?.stopRadio()
                                        binder?.player?.forcePlay(item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch))
                                    }
                                ),
                            disableScrollingText = disableScrollingText
                        )
                    }
                }
                is Innertube.AlbumItem -> {
                    AlbumItem(
                        yearCentered = false,
                        album = item,
                        thumbnailSizePx = thumbnailSizePx,
                        thumbnailSizeDp = thumbnailSizeDp,
                        alternative = true,
                        showInfo = false,
                        modifier = Modifier.clip(uiRoundnessShape()),
                        disableScrollingText = disableScrollingText
                    )
                }
                is Innertube.PlaylistItem -> {

                    PlaylistItem(
                        playlist = item,
                        thumbnailSizePx = thumbnailSizePx,
                        thumbnailSizeDp = thumbnailSizeDp,
                        showSongsCount = false,
                        alternative = true,
                        showName = false,
                        showInfo = false,
                        isYoutubePlaylist = true,
                        modifier = Modifier.clip(uiRoundnessShape()),
                        disableScrollingText = disableScrollingText
                    )
                }
                is Innertube.ArtistItem -> {

                    ArtistItem(
                        artist = item,
                        thumbnailSizePx = thumbnailSizePx,
                        thumbnailSizeDp = thumbnailSizeDp,
                        alternative = true,
                        showName = false,
                        modifier = Modifier.clip(uiRoundnessShape()),
                        disableScrollingText = disableScrollingText
                    )
                }
                else -> {}
            }
            if (item !is Innertube.SongItem && item !is Innertube.VideoItem) {
                SearchResultCardText(
                    item = item,
                    tabIndex = tabIndex,
                    centered = true,
                    disableScrollingText = disableScrollingText,
                    modifier = Modifier.width((thumbnailSizeDp - 8.dp) * 0.8f),
                )
            }
        }
    }

    val downloadStatesMap = remember { mutableStateMapOf<String, DownloadedStateMedia>() }

    CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
    ItemsGridPage(
        contentPadding = rememberPageChromeContentPadding(
            base = PaddingValues(bottom = Dimensions.bottomSpacer),
            topInsetProvider = topContentInsetProvider,
        ),
        searchQuery = query,
        filterContentType = filterContentType,
        tag = "searchResults/$query/${getTabName(tabIndex)}",
        itemsPageProvider = { continuation ->
            if (preview) {
                Result.success(themePreviewSearchPage(tabIndex, continuation))
            } else if (continuation == null) {
                Innertube.searchPage(
                    query = query,
                    params = getSearchParams(tabIndex),
                    fromMusicShelfRendererContent = getItemFrom(tabIndex)
                )
            } else {
                Innertube.searchPageContinuation(
                    continuation = continuation,
                    fromMusicShelfRendererContent = getItemFrom(tabIndex)
                )
            }
        },
        headerContent = headerContent,
        itemContent = { itemContent(it) },
        loadedItemsState = loadedItems,
        searchTrackRows = searchTrackRows,
        itemPlaceholderContent = { item ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = Dimensions.itemsVerticalPadding),
            ) {
                when (tabIndex) {
                    0 -> {
                        val song = (item as? Innertube.SongItem)?.asMediaItem?.asSong
                        SongItemPlaceholder(title = song?.cleanTitle(), artist = song?.cleanArtistsText())
                    }
                    3 -> VideoItemPlaceholder(
                        thumbnailWidthDp = 128.dp,
                        thumbnailHeightDp = 72.dp,
                        video = item as? Innertube.VideoItem,
                    )
                    else -> {
                        ItemContainer(true, thumbnailSizeDp) {
                            ItemArtworkPlaceholder(
                                thumbnailSizeDp,
                                card = true,
                                shape = if (tabIndex == 2) artistThumbnailShape() else thumbnailShape(),
                            )
                        }
                        SearchResultCardText(
                            item = item,
                            tabIndex = tabIndex,
                            centered = true,
                            disableScrollingText = disableScrollingText,
                            modifier = Modifier.width((thumbnailSizeDp - 8.dp) * 0.8f),
                            loading = true,
                        )
                    }
                }
            }
        },
        thumbnailSizeDp = thumbnailSizeDp
    )
    }
}

private fun getTabName(tabIndex: Int): String = when (tabIndex) {
    0 -> "songs"
    1 -> "albums"
    2 -> "artists"
    3 -> "videos"
    4 -> "playlists"
    5 -> "featured"
    6 -> "podcasts"
    else -> ""
}

private fun getSearchParams(tabIndex: Int): String = when (tabIndex) {
    0 -> Innertube.SearchFilter.Song.value
    1 -> Innertube.SearchFilter.Album.value
    2 -> Innertube.SearchFilter.Artist.value
    3 -> Innertube.SearchFilter.Video.value
    4 -> Innertube.SearchFilter.CommunityPlaylist.value
    5 -> Innertube.SearchFilter.FeaturedPlaylist.value
    6 -> Innertube.SearchFilter.Podcast.value
    else -> ""
}

private fun getItemFrom(tabIndex: Int): (MusicShelfRenderer.Content) -> Innertube.Item? = when (tabIndex) {
    0 -> Innertube.SongItem.Companion::from
    1 -> Innertube.AlbumItem.Companion::from
    2 -> Innertube.ArtistItem.Companion::from
    3 -> Innertube.VideoItem.Companion::from
    else -> Innertube.PlaylistItem.Companion::from
}
