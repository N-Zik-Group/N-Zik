package app.n_zik.android.feature.search.results.screen

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.Download as OfflineDownload
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.options.ContentType
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.startPlaylistRowDownload
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.items.ItemArtworkPlaceholder
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.VideoItemPlaceholder
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.feature.library.artists.menu.OnlineArtistItemMenu
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistItemMenu
import app.n_zik.android.feature.search.components.paging.ItemsPage
import app.n_zik.android.feature.search.components.paging.onlineSearchTrackIds
import app.n_zik.android.feature.search.components.paging.rememberOnlineSearchTrackRows
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.innertube.Innertube

@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@Composable
fun OnlineSearchList(
    topContentInsetProvider: () -> Dp,
    query: String,
    tabIndex: Int,
    filterContentType: ContentType,
    navController: NavController,
    disableScrollingText: Boolean,
    preset: DisplayPreset,
    headerContent: @Composable (textButton: (@Composable () -> Unit)?) -> Unit,
) {
    val thumbnailSizeDp = preset.artworkSize
    val preview = LocalThemePreview.current != null
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current

    val loadedItems = remember { mutableStateOf<List<Innertube.Item>>(emptyList()) }
    val marks = rememberResultMarks(loadedItems, preview)

    val downloads by if (preview) remember { mutableStateOf(emptyMap<String, OfflineDownload>()) }
    else MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val downloadsMapState = downloads
    val downloadStatesMap = remember(downloadsMapState) {
        downloadsMapState.mapValues { (_, download) ->
            if (download.state == Download.STATE_COMPLETED) DownloadedStateMedia.DOWNLOADED
            else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
        }
    }

    val playlistSwipeLeftAction by rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
    val playlistSwipeRightAction by rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)

    val trackIds = remember(loadedItems.value) { loadedItems.value.onlineSearchTrackIds() }
    val searchTrackRows = rememberOnlineSearchTrackRows(trackIds, query)
    val storedRows = searchTrackRows.rows
    val linkedCredits by rememberSongRowArtistCredits(remember(trackIds) { trackIds.toList() })
    val menuLabel = stringResource(R.string.common_menu_label)

    val itemContent: @Composable LazyItemScope.(Innertube.Item) -> Unit = { item ->
        when (item) {
            is Innertube.SongItem, is Innertube.VideoItem -> {
                val media = when (item) {
                    is Innertube.SongItem -> item.asMediaItem
                    else -> (item as Innertube.VideoItem).asMediaItem
                }
                SwipeablePlaylistItem(
                    mediaItem = media,
                    onPlayNext = { binder?.player.playNextFromSwipe(media.fromSurface(PlaybackSurface.OnlineSearch)) },
                    onDownload = {
                        if (item is Innertube.VideoItem) Toaster.w(R.string.search_video_download_unsupported_message)
                        else if (!preview) startPlaylistRowDownload(context, media)
                    },
                    onEnqueue = { binder?.player?.enqueueFromSwipe(media.fromSurface(PlaybackSurface.OnlineSearch)) },
                    downloadStateParam = downloadsMapState[media.mediaId]?.state ?: Download.STATE_STOPPED,
                    downloadedStateMediaParam = downloadStatesMap[media.mediaId] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED,
                    swipeLeftActionParam = playlistSwipeLeftAction,
                    swipeRightActionParam = playlistSwipeRightAction,
                ) {
                    if (item is Innertube.SongItem) {
                        SearchSongResult(item, preset, storedRows[item.key], linkedCredits[item.key].orEmpty(), navController)
                    } else if (item is Innertube.VideoItem) {
                        SearchVideoResult(item, preset, storedRows[item.key], linkedCredits, marks.videos[item.key], navController, disableScrollingText)
                    }
                }
            }
            else -> {
                OnlineEntityRow(
                    item = item,
                    tabIndex = tabIndex,
                    thumbnailSizeDp = thumbnailSizeDp,
                    disableScrollingText = disableScrollingText,
                    bookmarkState = marks.bookmark(item),
                    menuLabel = menuLabel,
                    navController = navController,
                    onMenu = { menu ->
                        menuState.display(menu)
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                )
            }
        }
    }

    CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
        ItemsPage(
            contentPadding = rememberPageChromeContentPadding(
                base = PaddingValues(bottom = Dimensions.bottomSpacer),
                topInsetProvider = topContentInsetProvider,
            ),
            searchQuery = query,
            filterContentType = filterContentType,
            tag = "searchResults/$query/${searchTabName(tabIndex)}",
            itemsPageProvider = { continuation ->
                onlineSearchPage(query, tabIndex, continuation, preview)
            },
            headerContent = headerContent,
            itemContent = { itemContent(it) },
            loadedItemsState = loadedItems,
            searchTrackRows = searchTrackRows,
            itemPlaceholderContent = { item -> OnlineResultPlaceholder(item, preset, tabIndex, disableScrollingText) },
        )
    }
}

private class SearchResultMarks(
    val albums: Map<String, Boolean?>,
    val artists: Map<String, Boolean?>,
    val playlists: Map<String, Boolean>,
    val videos: Map<String, Boolean?>,
) {
    fun bookmark(item: Innertube.Item): Boolean? = when (item) {
        is Innertube.AlbumItem -> albums[item.key]
        is Innertube.ArtistItem -> artists[item.key]
        is Innertube.PlaylistItem -> playlists[item.key]
        else -> null
    }
}

@Composable
private fun rememberResultMarks(loadedItems: State<List<Innertube.Item>>, preview: Boolean): SearchResultMarks {
    val albumKeys by remember(loadedItems) {
        derivedStateOf {
            loadedItems.value.filterIsInstance<Innertube.AlbumItem>().map { it.key }
        }
    }
    val artistKeys by remember(loadedItems) {
        derivedStateOf {
            loadedItems.value.filterIsInstance<Innertube.ArtistItem>().map { it.key }
        }
    }
    val playlistKeys by remember(loadedItems) {
        derivedStateOf {
            loadedItems.value.filterIsInstance<Innertube.PlaylistItem>().map { it.key }
        }
    }
    val videoKeys by remember(loadedItems) {
        derivedStateOf {
            loadedItems.value.filterIsInstance<Innertube.VideoItem>().map { it.key }
        }
    }

    val albumBookmarkStatesMap by remember(preview, albumKeys) {
        if (preview) flowOf(emptyMap()) else BookmarkStateManager.getAlbumBookmarkStates(albumKeys)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val artistBookmarkStatesMap by remember(preview, artistKeys) {
        if (preview) flowOf(emptyMap()) else BookmarkStateManager.getArtistBookmarkStates(artistKeys)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val playlistBookmarkStatesMap by remember(preview, playlistKeys) {
        if (preview) flowOf(emptyMap()) else BookmarkStateManager.getPlaylistBookmarkStates(playlistKeys)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val videoLikeStatesMap by remember(preview, videoKeys) {
        if (preview) flowOf(emptyMap()) else LikeStateManager.getLikeStates(videoKeys)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    return SearchResultMarks(albumBookmarkStatesMap, artistBookmarkStatesMap, playlistBookmarkStatesMap, videoLikeStatesMap)
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@Composable
private fun OnlineEntityRow(
    item: Innertube.Item,
    tabIndex: Int,
    thumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    bookmarkState: Boolean?,
    menuLabel: String,
    navController: NavController,
    onMenu: (@Composable () -> Unit) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .searchResultActions(
                artwork = searchResultArtwork(item is Innertube.ArtistItem, thumbnailSizeDp, grid = false),
                onClick = {
                    when (tabIndex) {
                        1 -> navController.navigate("${NavRoutes.album.name}/${item.key}")
                        2 -> navController.navigate("${NavRoutes.artist.name}/${item.key}")
                        4, 5, 6 -> navController.navigate(onlinePlaylistRoute(item.key))
                    }
                },
                onLongClickLabel = menuLabel,
                onLongClick = {
                    when (item) {
                        is Innertube.AlbumItem -> onMenu {
                            OnlineAlbumItemMenu(navController = navController, album = item).MenuComponent()
                        }
                        is Innertube.PlaylistItem -> onMenu {
                            OnlinePlaylistItemMenu(navController = navController, playlist = item).MenuComponent()
                        }
                        is Innertube.ArtistItem -> onMenu {
                            OnlineArtistItemMenu(navController = navController, artist = item).MenuComponent()
                        }
                        else -> Unit
                    }
                }
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OnlineEntityArtwork(item, tabIndex, thumbnailSizeDp, bookmarkState)
        SearchResultCardText(
            item = item,
            tabIndex = tabIndex,
            centered = false,
            disableScrollingText = disableScrollingText,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun OnlineEntityArtwork(item: Innertube.Item, tabIndex: Int, thumbnailSizeDp: Dp, bookmarkState: Boolean?) {
    val shape = if (item is Innertube.ArtistItem) artistThumbnailShape() else thumbnailShape()
    Box {
        ImageCacheFactory.Thumbnail(
            shape = shape,
            thumbnailUrl = when (item) {
                is Innertube.AlbumItem -> item.thumbnail?.url
                is Innertube.PlaylistItem -> item.thumbnail?.url
                is Innertube.ArtistItem -> item.thumbnail?.url
                else -> null
            },
            contentScale = if (tabIndex == 1 || tabIndex == 5 || tabIndex == 6) ContentScale.FillWidth else ContentScale.Crop,
            modifier = Modifier
                .size(thumbnailSizeDp)
                .clip(shape)
        )
        if (item is Innertube.PlaylistItem) {
            Image(
                painter = painterResource(R.drawable.ytmusic),
                colorFilter = ColorFilter.tint(Color.Red),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(all = 5.dp)
                    .size(30.dp),
                contentDescription = stringResource(R.string.accessibility_youtube_playlist),
                contentScale = ContentScale.Fit
            )
        }
        if (bookmarkState != null) {
            HeaderIconButton(
                onClick = {},
                icon = when (bookmarkState) {
                    false -> R.drawable.bookmark_slash
                    else -> R.drawable.bookmark
                },
                color = when (bookmarkState) {
                    false -> colorPalette().red
                    else -> colorPalette().favoritesIcon
                },
                iconSize = 12.dp,
                placementModifier = Modifier.align(Alignment.BottomStart)
                    .absoluteOffset(x = (-8).dp)
            )
        }
    }
}

@Composable
private fun OnlineResultPlaceholder(
    item: Innertube.Item?,
    preset: DisplayPreset,
    tabIndex: Int,
    disableScrollingText: Boolean,
) {
    val thumbnailSizeDp = preset.artworkSize
    when (tabIndex) {
        0 -> {
            val song = (item as? Innertube.SongItem)?.asMediaItem?.asSong
            SongItemPlaceholder(display = preset.layout, title = song?.cleanTitle(), artist = song?.cleanArtistsText())
        }
        3 -> VideoItemPlaceholder(
            thumbnailWidthDp = preset.searchVideoWidth,
            thumbnailHeightDp = preset.searchVideoWidth * (9f / 16f),
            alternative = preset.layout.isGrid,
            video = item as? Innertube.VideoItem,
        )
        else -> Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ItemArtworkPlaceholder(
                thumbnailSizeDp,
                card = false,
                shape = if (tabIndex == 2) artistThumbnailShape() else thumbnailShape(),
            )
            SearchResultCardText(
                item = item,
                tabIndex = tabIndex,
                centered = false,
                disableScrollingText = disableScrollingText,
                modifier = Modifier.weight(1f),
                loading = true,
            )
        }
    }
}
