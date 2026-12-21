package app.n_zik.android.feature.mood.screen

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.feature.library.artists.menu.OnlineArtistItemMenu
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistItemMenu
import app.n_zik.android.feature.library.songs.menu.SongItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.player.video.menu.VideoItemMenu
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.design.collection.CollectionPageStatus
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.data.models.library.Mood
import app.n_zik.android.models.Song
import app.n_zik.android.design.header.HeaderWithIcon
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.AlbumItemPlaceholder
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.items.ArtistItemPlaceholder
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.items.PlaylistItemPlaceholder
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.VideoItem
import app.n_zik.android.design.items.VideoItemPlaceholder
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.px
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.data.downloads.utils.startPlaylistRowDownload
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.BrowseResult
import app.n_zik.innertube.requests.catalogue.browseCategory

internal const val defaultBrowseId = "FEmusic_moods_and_genres_category"

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun MoodList(
    navController: NavController,
    mood: Mood
) {

    val browseId = mood.browseId ?: defaultBrowseId
    val params = mood.params
    val generation = Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA).value
    var moodPage by key(generation, browseId, params) {
        persist<Result<BrowseResult>>("moods/$browseId${params?.let { "/$it" } ?: ""}/$generation")
    }

    LaunchedEffect(generation, browseId, params) {
        val result = withContext(NzikDispatchers.DATA) {
            Innertube.browseCategory(browseId = browseId, params = params)
        } ?: return@LaunchedEffect
        if (generation != Innertube.browseSessionGeneration.value) return@LaunchedEffect
        moodPage = retainLastDiscoveryResult(moodPage, result)
    }

    val thumbnailSizeDp = Dimensions.thumbnails.album
    val thumbnailSizePx = thumbnailSizeDp.px
    val forceShimmer = forceLoadingShimmerPreview()

    val lazyListState = rememberLazyListState()


    val sectionTextModifier = Modifier
        .padding(horizontal = 16.dp)
        .padding(top = 24.dp, bottom = 8.dp)

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current

    Box(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
    ) {
        val transition = rememberShimmerTransition(moodPage == null)
        transition.Content {
            moodPage?.getOrNull()?.let { moodResult ->
                val moodSongIds = remember(moodResult) {
                    moodResult.items.flatMap { section ->
                        section.items.filterIsInstance<Innertube.SongItem>().mapNotNull { it.key }
                    }.distinct()
                }
                val likeStatesMap by remember(moodSongIds) {
                    LikeStateManager.getLikeStates(moodSongIds)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
                val playlistStatesMap by remember(moodSongIds) {
                    PlaylistStateManager.getPlaylistStates(moodSongIds)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

                val moodSongs = remember(moodResult) {
                    moodResult.items.flatMap { section ->
                        section.items.filterIsInstance<Innertube.SongItem>()
                    }
                }
                val downloadsMapState by MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(initialValue = MyDownloadHelper.visibleDownloads.value, context = NzikDispatchers.DATA)
                val downloadedIds by remember {
                    derivedStateOf {
                        downloadsMapState.values
                            .filter { it.state == Download.STATE_COMPLETED }
                            .mapTo(HashSet()) { it.request.id }
                    }
                }
                val downloadStatesMap by remember {
                    derivedStateOf {
                        moodSongs.associate { song ->
                            (song.key ?: "") to if ((song.key ?: "") in downloadedIds) DownloadedStateMedia.DOWNLOADED else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
                        }
                    }
                }

                // Hoisted swipe action preferences
                val playlistSwipeLeftAction by rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
                val playlistSwipeRightAction by rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)

                CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
                LazyColumn(
                    contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
                    state = lazyListState,

                    modifier = Modifier
                        .background(colorPalette().background0)
                        .fillMaxSize()
                ) {
                    item(
                        key = "header",
                        contentType = 0
                    ) {
                        MoodCategoryHeader(mood.name)
                    }

                    moodResult.items.filter { section -> section.items.any { it.key != defaultBrowseId } }.forEach { item ->
                        item {
                            BasicText(
                                text = item.title,
                                style = typography().m.semiBold,
                                modifier = sectionTextModifier
                            )
                        }
                        item {
                            val sectionAlbumKeys = remember(item) { item.items.filterIsInstance<Innertube.AlbumItem>().mapNotNull { it.key } }
                            val sectionAlbumBookmarkStatesMap by remember(sectionAlbumKeys) {
                                BookmarkStateManager.getAlbumBookmarkStates(sectionAlbumKeys)
                            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
                            val sectionArtistKeys = remember(item) { item.items.filterIsInstance<Innertube.ArtistItem>().mapNotNull { it.key } }
                            val sectionArtistBookmarkStatesMap by remember(sectionArtistKeys) {
                                BookmarkStateManager.getArtistBookmarkStates(sectionArtistKeys)
                            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
                            val sectionPlaylistKeys = remember(item) { item.items.filterIsInstance<Innertube.PlaylistItem>().mapNotNull { it.key } }
                            val sectionPlaylistBookmarkStatesMap by remember(sectionPlaylistKeys) {
                                BookmarkStateManager.getPlaylistBookmarkStates(sectionPlaylistKeys)
                            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

                            LazyRow {
                                items(items = item.items, key = { it.key }) { childItem ->
                                    if (childItem.key == defaultBrowseId) return@items
                                    if (forceShimmer) {
                                        when (childItem) {
                                            is Innertube.AlbumItem -> AlbumItemPlaceholder(
                                                thumbnailSizeDp, alternative = true,
                                                metadataLines = if (childItem.year.isNullOrBlank()) 0 else 1,
                                                title = childItem.title, metadata = childItem.year?.let(::listOf),
                                            )
                                            is Innertube.ArtistItem -> ArtistItemPlaceholder(
                                                thumbnailSizeDp, alternative = true,
                                                showSubscribers = childItem.subscribersCountText != null,
                                                title = childItem.title, subscribers = childItem.subscribersCountText,
                                            )
                                            is Innertube.PlaylistItem -> PlaylistItemPlaceholder(
                                                thumbnailSizeDp, alternative = true, showChannel = childItem.channel?.name != null,
                                                title = childItem.title, channel = childItem.channel?.name,
                                            )
                                            is Innertube.SongItem -> SongItemPlaceholder(
                                                Modifier.width(300.dp), title = childItem.title,
                                                artist = childItem.authors.artistEntryNames().joinToString(", "),
                                            )
                                            is Innertube.VideoItem -> VideoItemPlaceholder(
                                                72.dp, 128.dp, alternative = true,
                                                video = childItem,
                                            )
                                            else -> Unit
                                        }
                                        return@items
                                    }
                                    when (childItem) {
                                        is Innertube.AlbumItem -> AlbumItem(
                                            album = childItem,
                                            thumbnailSizePx = thumbnailSizePx,
                                            thumbnailSizeDp = thumbnailSizeDp,
                                            alternative = true,
                                            bookmarkState = sectionAlbumBookmarkStatesMap[childItem.key],
                                            observeBookmarkState = false,
                                            modifier = Modifier.clip(uiRoundnessShape()).combinedClickable(
                                                onClick = {
                                                    childItem.info?.endpoint?.browseId?.let {
                                                        navController.navigate(route = "${NavRoutes.album.name}/$it")
                                                    }
                                                },
                                                onLongClick = {
                                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    menuState.display {
                                                        OnlineAlbumItemMenu(
                                                            navController = navController,
                                                            album = childItem
                                                        ).MenuComponent()
                                                    }
                                                }
                                            ),
                                            disableScrollingText = disableScrollingText
                                        )

                                        is Innertube.ArtistItem -> ArtistItem(
                                            artist = childItem,
                                            thumbnailSizePx = thumbnailSizePx,
                                            thumbnailSizeDp = thumbnailSizeDp,
                                            alternative = true,
                                            bookmarkState = sectionArtistBookmarkStatesMap[childItem.key],
                                            observeBookmarkState = false,
                                            modifier = Modifier.clip(uiRoundnessShape()).combinedClickable(
                                                onClick = {
                                                    childItem.info?.endpoint?.browseId?.let {
                                                        navController.navigate(route = "${NavRoutes.artist.name}/$it")
                                                    }
                                                },
                                                onLongClick = {
                                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    menuState.display {
                                                        OnlineArtistItemMenu(navController = navController, artist = childItem).MenuComponent()
                                                    }
                                                }
                                            ),
                                            disableScrollingText = disableScrollingText
                                        )

                                        is Innertube.PlaylistItem -> PlaylistItem(
                                            playlist = childItem,
                                            thumbnailSizePx = thumbnailSizePx,
                                            thumbnailSizeDp = thumbnailSizeDp,
                                            alternative = true,
                                            isBookmarked = sectionPlaylistBookmarkStatesMap[childItem.key],
                                            modifier = Modifier.clip(uiRoundnessShape()).combinedClickable(
                                                onClick = {
                                                    childItem.info?.endpoint?.let { endpoint ->
                                                        val route = if (isPodcastBrowseId(endpoint.browseId)) NavRoutes.podcast else NavRoutes.playlist
                                                        navController.navigate(route = "${route.name}/${endpoint.browseId}")
                                                    }
                                                },
                                                onLongClick = {
                                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    menuState.display {
                                                        OnlinePlaylistItemMenu(
                                                            navController = navController,
                                                            playlist = childItem
                                                        ).MenuComponent()
                                                    }
                                                }
                                            ),
                                            disableScrollingText = disableScrollingText
                                        )

                                        is Innertube.SongItem -> {
                                            SwipeablePlaylistItem(
                                                mediaItem = childItem.asMediaItem,
                                                onPlayNext = { binder?.player.playNextFromSwipe(childItem.asMediaItem.fromSurface(PlaybackSurface.Moods)) },
                                                onDownload = { startPlaylistRowDownload(context, childItem.asMediaItem) },
                                                onEnqueue = { binder?.player?.enqueueFromSwipe(childItem.asMediaItem.fromSurface(PlaybackSurface.Moods)) },
                                                downloadStateParam = downloadsMapState[childItem.key]?.state ?: Download.STATE_STOPPED,
                                                downloadedStateMediaParam = downloadStatesMap[childItem.key] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED,
                                                swipeLeftActionParam = playlistSwipeLeftAction,
                                                swipeRightActionParam = playlistSwipeRightAction
                                            ) {
                                                SongItem(
                                                    song = childItem.asMediaItem.asSong ?: Song.makePlaceholder(""),
                                                    isLiked = likeStatesMap[childItem.key],
                                                    inPlaylist = playlistStatesMap[childItem.key],
                                                    navController = navController,
                                                    modifier = Modifier.width(300.dp).clip(uiRoundnessShape()).combinedClickable(
                                                        onClick = {
                                                            binder?.stopRadio()
                                                            binder?.player?.forcePlay(childItem.asMediaItem.fromSurface(PlaybackSurface.Moods))
                                                        },
                                                        onLongClick = {
                                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            menuState.display {
                                                                SongItemMenu(
                                                                    navController = navController,
                                                                    song = childItem.asMediaItem.asSong,
                                                                    sourceMediaItem = { childItem.asMediaItem.fromSurface(PlaybackSurface.Moods) },
                                                                ).MenuComponent()
                                                            }
                                                        }
                                                    ),
                                                    onClick = {
                                                        binder?.stopRadio()
                                                        binder?.player?.forcePlay(childItem.asMediaItem.fromSurface(PlaybackSurface.Moods))
                                                    }
                                                )
                                            }
                                        }

                                        is Innertube.VideoItem -> {
                                            SwipeablePlaylistItem(
                                                mediaItem = childItem.asMediaItem,
                                                onPlayNext = { binder?.player.playNextFromSwipe(childItem.asMediaItem.fromSurface(PlaybackSurface.Moods)) },
                                                onDownload = { Toaster.w(R.string.search_video_download_unsupported_message) },
                                                onEnqueue = { binder?.player?.enqueueFromSwipe(childItem.asMediaItem.fromSurface(PlaybackSurface.Moods)) },
                                                downloadStateParam = downloadsMapState[childItem.key]?.state ?: Download.STATE_STOPPED,
                                                downloadedStateMediaParam = downloadStatesMap[childItem.key] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED,
                                                swipeLeftActionParam = playlistSwipeLeftAction,
                                                swipeRightActionParam = playlistSwipeRightAction
                                            ) {
                                                VideoItem(
                                                    video = childItem,
                                                    thumbnailWidthDp = 128.dp,
                                                    thumbnailHeightDp = 72.dp,
                                                    alternative = true,
                                                    modifier = Modifier
                                                        .background(colorPalette().background0)
                                                        .clip(uiRoundnessShape()).combinedClickable(
                                                            onClick = {
                                                                binder?.stopRadio()
                                                                binder?.player?.forcePlay(childItem.asMediaItem.fromSurface(PlaybackSurface.Moods))
                                                            },
                                                            onLongClick = {
                                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                menuState.display {
                                                                    VideoItemMenu(
                                                                        navController = navController,
                                                                        mediaItem = childItem.asMediaItem.fromSurface(PlaybackSurface.Moods)
                                                                    ).MenuComponent()
                                                                }
                                                            }
                                                        ),
                                                    disableScrollingText = disableScrollingText
                                                )
                                            }
                                        }

                                        else -> {}
                                    }
                                }
                            }
                        }
                    }

                }
                }
            }
            if (moodPage?.exceptionOrNull() != null) {
                CollectionPageStatus {
                    BasicText(
                        text = stringResource(R.string.recommendations_load_failed_message),
                        style = typography().s.secondary.center,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        transition.Placeholder {
            val loadingSections = remember(browseId, params) { MoodLoadingSection.entries.shuffled().take(3) }
            LazyColumn(
                userScrollEnabled = false,
                modifier = Modifier.fillMaxSize(),
                contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
            ) {
                item(key = "header") { MoodCategoryHeader(mood.name) }
                items(loadingSections, key = { "category-loading-${it.name}" }) { section ->
                    ItemTextPlaceholder(null, typography().m.semiBold, sectionTextModifier, width = 0.28f)
                    MoodSectionPlaceholder(section, thumbnailSizeDp)
                }
            }
        }
    }
}

private enum class MoodLoadingSection { Songs, Artists, Albums, Playlists, Videos }

@Composable
private fun MoodSectionPlaceholder(section: MoodLoadingSection, thumbnailSize: Dp) {
    LazyRow(userScrollEnabled = false) {
        items(4, key = { it }, contentType = { "loading" }) {
            when (section) {
                MoodLoadingSection.Songs -> SongItemPlaceholder(Modifier.width(300.dp))
                MoodLoadingSection.Artists -> ArtistItemPlaceholder(thumbnailSize, alternative = true, showSubscribers = true)
                MoodLoadingSection.Albums -> AlbumItemPlaceholder(thumbnailSize, alternative = true, metadataLines = 1)
                MoodLoadingSection.Playlists -> PlaylistItemPlaceholder(thumbnailSize, alternative = true, showChannel = true)
                MoodLoadingSection.Videos -> VideoItemPlaceholder(72.dp, 128.dp, alternative = true, metadataLines = 2)
            }
        }
    }
}

@Composable
private fun MoodCategoryHeader(title: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        HeaderWithIcon(
            title = title,
            iconId = R.drawable.globe,
            enabled = true,
            showIcon = true,
            modifier = Modifier,
            onClick = {},
        )
    }
}
