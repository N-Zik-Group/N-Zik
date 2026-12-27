package app.n_zik.android.feature.search.results.screen

import app.n_zik.android.feature.search.components.paging.ItemsPage
import app.n_zik.android.feature.search.components.paging.onlineSearchTrackIds
import app.n_zik.android.feature.search.components.paging.rememberOnlineSearchTrackRows
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.feature.library.artists.menu.OnlineArtistItemMenu
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.core.media.options.ContentType
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.items.ItemArtworkPlaceholder
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.android.design.items.VideoItemPlaceholder
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.downloads.startPlaylistRowDownload
import app.n_zik.innertube.Innertube
import androidx.media3.exoplayer.offline.Download as OfflineDownload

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

    val loadedItems = remember { androidx.compose.runtime.mutableStateOf<List<Innertube.Item>>(emptyList()) }

    val albumKeys by remember {
        derivedStateOf {
            loadedItems.value.filterIsInstance<Innertube.AlbumItem>().map { it.key }
        }
    }
    val artistKeys by remember {
        derivedStateOf {
            loadedItems.value.filterIsInstance<Innertube.ArtistItem>().map { it.key }
        }
    }
    val playlistKeys by remember {
        derivedStateOf {
            loadedItems.value.filterIsInstance<Innertube.PlaylistItem>().map { it.key }
        }
    }
    val videoKeys by remember {
        derivedStateOf {
            loadedItems.value.filterIsInstance<Innertube.VideoItem>().map { it.key }
        }
    }

    val albumBookmarkStatesMap by remember(albumKeys) {
        if (preview) flowOf(emptyMap()) else BookmarkStateManager.getAlbumBookmarkStates(albumKeys)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val artistBookmarkStatesMap by remember(artistKeys) {
        if (preview) flowOf(emptyMap()) else BookmarkStateManager.getArtistBookmarkStates(artistKeys)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val playlistBookmarkStatesMap by remember(playlistKeys) {
        if (preview) flowOf(emptyMap()) else BookmarkStateManager.getPlaylistBookmarkStates(playlistKeys)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val videoLikeStatesMap by remember(videoKeys) {
        if (preview) flowOf(emptyMap()) else LikeStateManager.getLikeStates(videoKeys)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    // Hoisted download states
    val downloads by if (preview) remember { androidx.compose.runtime.mutableStateOf(emptyMap<String, OfflineDownload>()) }
    else MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val downloadsMapState = downloads
    val downloadStatesMap = remember(downloadsMapState) {
        downloadsMapState.mapValues { (_, download) ->
            if (download.state == Download.STATE_COMPLETED) DownloadedStateMedia.DOWNLOADED
            else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
        }
    }

    // Hoisted swipe action preferences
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
                        SearchVideoResult(item, preset, storedRows[item.key], linkedCredits, videoLikeStatesMap[item.key], navController, disableScrollingText)
                    }
                }
            }
            else -> {
                val bookmarkState = when (item) {
                    is Innertube.AlbumItem -> albumBookmarkStatesMap[item.key]
                    is Innertube.ArtistItem -> artistBookmarkStatesMap[item.key]
                    is Innertube.PlaylistItem -> playlistBookmarkStatesMap[item.key]
                    else -> null
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(uiRoundnessShape())
                        .combinedClickable(
                            onClick = {
                                when (tabIndex) {
                                    1 -> navController.navigate("${NavRoutes.album.name}/${item.key}")
                                    2 -> navController.navigate("${NavRoutes.artist.name}/${item.key}")
                                    4, 5, 6 -> navController.navigate(onlinePlaylistRoute(item.key))
                                }
                            },
                            onLongClickLabel = menuLabel,
                            onLongClick = {
                                if (item is Innertube.AlbumItem) {
                                    menuState.display {
                                        OnlineAlbumItemMenu(
                                            navController = navController,
                                            album = item
                                        ).MenuComponent()
                                    }
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                } else if (item is Innertube.PlaylistItem) {
                                    menuState.display {
                                        OnlinePlaylistItemMenu(
                                            navController = navController,
                                            playlist = item
                                        ).MenuComponent()
                                    }
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                } else if (item is Innertube.ArtistItem) {
                                    menuState.display {
                                        OnlineArtistItemMenu(navController = navController, artist = item).MenuComponent()
                                    }
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            }
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        ImageCacheFactory.Thumbnail(
                            shape = if (item is Innertube.ArtistItem) artistThumbnailShape() else thumbnailShape(),
                            thumbnailUrl = when (item) {
                                is Innertube.AlbumItem -> item.thumbnail?.url
                                is Innertube.PlaylistItem -> item.thumbnail?.url
                                is Innertube.ArtistItem -> item.thumbnail?.url
                                else -> null
                            },
                            contentScale = if (tabIndex == 1 || tabIndex == 5 || tabIndex == 6) ContentScale.FillWidth else ContentScale.Crop,
                            modifier = Modifier
                                .size(thumbnailSizeDp)
                                .clip(if (item is Innertube.ArtistItem) artistThumbnailShape() else thumbnailShape())
                        )
                        if (item is Innertube.PlaylistItem) {
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ytmusic),
                                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.Red),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(all = 5.dp)
                                    .size(30.dp),
                                contentDescription = androidx.compose.ui.res.stringResource(R.string.accessibility_youtube_playlist),
                                contentScale = ContentScale.Fit
                            )
                        }
                        if (bookmarkState != null)
                            HeaderIconButton(
                                onClick = {},
                                icon = when(bookmarkState) {
                                    false -> R.drawable.bookmark_slash
                                    else -> R.drawable.bookmark
                                },
                                color = when(bookmarkState) {
                                    false -> colorPalette().red
                                    else -> colorPalette().favoritesIcon
                                },
                                iconSize = 12.dp,
                                placementModifier = Modifier.align(Alignment.BottomStart)
                                                   .absoluteOffset(x = (-8).dp)
                            )
                    }

                    SearchResultCardText(
                        item = item,
                        tabIndex = tabIndex,
                        centered = false,
                        disableScrollingText = disableScrollingText,
                        modifier = Modifier.weight(1f),
                    )
                }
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
        itemPlaceholderContent = { item ->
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
    )
    }
}
