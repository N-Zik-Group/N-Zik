package app.n_zik.android.feature.library.playlists.local.screen.tracks

import android.content.Context
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.downloads.startPlaylistRowDownload
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.maxSongsInQueueKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.queueSwipeLeftActionKey
import app.n_zik.android.data.settings.queueSwipeRightActionKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.android.design.collection.CollectionFavoritesKind
import app.n_zik.android.design.collection.rememberCollectionFavoritesButton
import app.n_zik.android.design.glass.feedback.glassGlobalIndication
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.feature.library.playlists.components.PositionLock
import app.n_zik.android.feature.library.playlists.components.rememberPlaylistDownloadStates
import app.n_zik.android.feature.library.playlists.components.removeStoredPlaylistSongs
import app.n_zik.android.feature.library.playlists.local.screen.actions.PlaylistSongsSort
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.excludeMediaItems
import app.n_zik.android.playback.controls.playCollectionSelection
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.playback.utils.Shuffler

@UnstableApi
@ExperimentalFoundationApi
@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun LocalPlaylistTrackList(
    lazyListState: LazyListState,
    playlistId: Long,
    playlist: Playlist?,
    preview: ThemePreviewSession?,
    profileOwner: ProfileStorageIdentity?,
    loadedItemsAvailable: Boolean,
    items: List<Song>,
    itemsOnDisplay: () -> List<Song>,
    onItemsOnDisplayChanged: (List<Song>) -> Unit,
    query: String,
    search: Search,
    forceShimmer: Boolean,
    onDeviceOnly: Boolean,
    parentalControlEnabled: Boolean,
    membershipEditable: Boolean,
    songProjectionReady: Boolean,
    recommendationsOnDisplay: Set<String>,
    sort: PlaylistSongsSort,
    positionLock: PositionLock,
    itemSelector: ItemSelector<Song>,
    getSongs: () -> List<Song>,
    playbackItem: (Song) -> MediaItem,
    podcastEpisodeFallback: String?,
    binder: PlayerServiceModern.Binder?,
    coroutineScope: CoroutineScope,
    navController: NavController,
    dialogs: @Composable () -> Unit,
    header: @Composable (Button?) -> Unit,
) {
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val trackPlaybackRequest = remember(playlistId) { mutableStateOf<Job?>(null) }
    fun canReorderTracks() = playlist.allowsTrackReorder() && !onDeviceOnly && sort.canDrag(positionLock)
    val reorderingState = rememberLocalPlaylistReordering(
        lazyListState = lazyListState,
        playlistId = playlistId,
        canReorderTracks = ::canReorderTracks,
        getQuery = { search.filterQuery },
        isProjectionReady = songProjectionReady,
        getItemsOnDisplay = itemsOnDisplay,
        onItemsOnDisplayChanged = onItemsOnDisplayChanged,
    )
    dialogs()
    val rippleIndication = glassGlobalIndication(ripple(bounded = false))

    val songIds = itemsOnDisplay().let { songs -> remember(songs) { songs.map { it.id } } }
    val favoriteItems = remember(items, onDeviceOnly, parentalControlEnabled) {
        projectLocalPlaylistSongs(
            songs = items,
            recommendations = emptyMap(),
            query = "",
            onDeviceOnly = onDeviceOnly,
            parentalControlEnabled = parentalControlEnabled,
        ).map(Song::asMediaItem)
    }
    val likeSongIds = remember(favoriteItems, songIds) {
        (favoriteItems.map { it.mediaId } + songIds).distinct()
    }
    val likeStatesMap by remember(likeSongIds) {
        LikeStateManager.getLikeStates(likeSongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val collectionFavorites = rememberTrackFavorites(
        itemSelector, getSongs, favoriteItems, playlist, preview, loadedItemsAvailable, playlistId, likeStatesMap,
    )
    val playlistStatesMap by remember(songIds) {
        PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    val (downloadsMapState, downloadStatesMap) = rememberPlaylistDownloadStates(songIds)

    val queueSwipeLeftAction by rememberPreference(queueSwipeLeftActionKey, QueueSwipeAction.RemoveFromQueue)
    val queueSwipeRightAction by rememberPreference(queueSwipeRightActionKey, QueueSwipeAction.PlayNext)

    Box(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
    ) {
        CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
            val displayedSongs = rememberDisplayedPlaylistRows(itemsOnDisplay(), onDeviceOnly, songProjectionReady)
            val rowFade = rememberShimmerRows(forceShimmer || displayedSongs.needsLoadingPlaceholders(songProjectionReady), 0)
            LazyColumn(
                contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
                state = lazyListState,
                modifier = Modifier
                    .background(colorPalette().background0)
                    .fillMaxSize()
            ) {
                item(key = "header", contentType = 0) { header(collectionFavorites) }
                localPlaylistSongRows(
                    rowFade,
                    rowModifier = rowFade.modifier(0),
                    displayedSongs = displayedSongs,
                    showSearchEmpty = showEmptySearch(query, songProjectionReady, itemsOnDisplay),
                    showPlaylistEmpty = showEmptyPlaylist(forceShimmer, songProjectionReady, query, displayedSongs),
                    songProjectionReady = songProjectionReady,
                    forceShimmer = forceShimmer,
                    recommendationIds = recommendationsOnDisplay,
                    reorderingState = reorderingState,
                    canReorder = { canReorderTracks() && query.isBlank() },
                    preview = preview,
                    rippleIndication = rippleIndication,
                    hapticFeedback = hapticFeedback,
                    podcastEpisodeFallback = podcastEpisodeFallback,
                    playbackItem = playbackItem,
                    membershipEditable = membershipEditable,
                    queueSwipeLeftAction = { queueSwipeLeftAction },
                    queueSwipeRightAction = { queueSwipeRightAction },
                    downloadState = { downloadsMapState[it]?.state ?: Download.STATE_STOPPED },
                    downloadedState = { downloadStatesMap[it] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED },
                    likeState = { likeStatesMap[it] },
                    playlistState = { playlistStatesMap[it] },
                    itemSelector = itemSelector,
                    navController = navController,
                    reserveDragAnchor = {
                        !onDeviceOnly && query.isBlank() && sort.canDrag(positionLock)
                    },
                    sortBy = { sort.sortBy },
                    onPlayNext = { sourceMediaItem ->
                        binder?.captureMenuQueueEdit()?.let { request ->
                            coroutineScope.launch(NzikDispatchers.UI) {
                                request.playNext(sourceMediaItem, context)
                            }
                        }
                    },
                    onRemoveFromQueue = { song ->
                        removeTrack(context, playlist, song, coroutineScope)
                    },
                    onDownload = { song -> startPlaylistRowDownload(context, song.asMediaItem) },
                    onEnqueue = { sourceMediaItem -> binder?.player?.enqueueFromSwipe(sourceMediaItem, context) },
                    onClick = { song ->
                        onTrackClick(song, itemSelector, search, binder, profileOwner) { activeBinder, owner ->
                            playTrack(
                                playbackItem(song), activeBinder, context, owner, trackPlaybackRequest,
                                coroutineScope, displayedSongs, playbackItem,
                            )
                        }
                    },
                )
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)

        PlaylistShuffleAction(lazyListState, binder, getSongs, itemSelector, playbackItem) {
            reorderingState.isAnyItemDragging
        }
    }
}

private fun PlaylistSongsSort.canDrag(positionLock: PositionLock) =
    !positionLock.isLocked() && sortBy == PlaylistSongSortBy.Custom && sortOrder == SortOrder.Ascending

@Composable
internal fun rememberDisplayedPlaylistRows(songs: List<Song>, onDeviceOnly: Boolean, ready: Boolean): List<Song> {
    // Fresh projections are already filtered. Retained rows may belong to a different device filter.
    if (!onDeviceOnly || ready) return songs
    return remember(songs) { songs.filter(Song::isLocal) }
}

@Composable
internal fun rememberPlaylistFavorites(favorites: List<MediaItem>, selected: List<Song>?): List<MediaItem> {
    if (selected == null) return favorites
    return remember(favorites, selected) {
        val targets = selected.mapTo(HashSet(), Song::id)
        favorites.filter { it.mediaId in targets }
    }
}

@Composable
private fun rememberTrackFavorites(
    itemSelector: ItemSelector<Song>,
    getSongs: () -> List<Song>,
    favoriteItems: List<MediaItem>,
    playlist: Playlist?,
    preview: ThemePreviewSession?,
    loadedItemsAvailable: Boolean,
    playlistId: Long,
    likeStatesMap: Map<String, Boolean?>,
): Button {
    val favoriteMediaItems = rememberPlaylistFavorites(favoriteItems, if (itemSelector.isActive) getSongs() else null)
    return rememberCollectionFavoritesButton(
        mediaItems = favoriteMediaItems,
        kind = if (playlistLinkKind(playlist?.browseId) == PlaylistLinkKind.YouTubePodcast) {
            CollectionFavoritesKind.Podcast
        } else {
            CollectionFavoritesKind.Playlist
        },
        enabled = preview == null && loadedItemsAvailable && playlist?.id == playlistId,
        collectionKey = playlistId,
        likeStates = likeStatesMap,
    )
}

private fun showEmptySearch(query: String, ready: Boolean, itemsOnDisplay: () -> List<Song>) =
    query.isNotBlank() && ready && itemsOnDisplay().isEmpty()

private fun showEmptyPlaylist(shimmer: Boolean, ready: Boolean, query: String, songs: List<Song>) =
    !shimmer && ready && query.isBlank() && songs.isEmpty()

private fun removeTrack(context: Context, target: Playlist?, song: Song, coroutineScope: CoroutineScope) {
    val owner = ProfileWorkOwner.capture(context)
    if (target != null && owner != null) coroutineScope.launch(NzikDispatchers.DATA) {
        val result = removeStoredPlaylistSongs(target, listOf(song.id), owner)
        if (!ProfileWorkOwner.isBound(context, owner)) return@launch
        if (result.failed > 0) Toaster.e(R.string.playlist_remove_songs_failed)
        else if (result.removed > 0) Toaster.s(
            "${context.resources.getString(R.string.common_delete_success)} \"${cleanPrefix(song.title)}\""
        )
    }
}

@UnstableApi
private fun onTrackClick(
    song: Song,
    itemSelector: ItemSelector<Song>,
    search: Search,
    binder: PlayerServiceModern.Binder?,
    profileOwner: ProfileStorageIdentity?,
    play: (PlayerServiceModern.Binder, ProfileStorageIdentity) -> Unit,
) {
    if (itemSelector.isActive) {
        search.hideIfEmpty()
        return
    }
    if (song.isUnmatched) {
        Toaster.w(R.string.player_matching_required_message)
        return
    }
    val activeBinder = binder ?: return
    val owner = profileOwner ?: return
    play(activeBinder, owner)
    search.hideIfEmpty()
}

@UnstableApi
private fun playTrack(
    selected: MediaItem,
    activeBinder: PlayerServiceModern.Binder,
    context: Context,
    owner: ProfileStorageIdentity,
    trackPlaybackRequest: MutableState<Job?>,
    coroutineScope: CoroutineScope,
    displayedSongs: List<Song>,
    playbackItem: (Song) -> MediaItem,
) {
    val player = activeBinder.player
    val canPlay = {
        activeBinder.player === player && !listenTogetherGuestLock.value &&
            ProfileWorkOwner.isBound(context, owner)
    }
    trackPlaybackRequest.value?.cancel()
    trackPlaybackRequest.value = coroutineScope.launch(NzikDispatchers.UI) {
        val eligible = withContext(NzikDispatchers.DATA) {
            player.excludeMediaItems(listOf(selected), context, reportAllExcluded = true).isNotEmpty()
        }
        if (!eligible || !canPlay()) return@launch
        val limit = context.preferences.getEnum(maxSongsInQueueKey, MaxSongs.Unlimited)
            .takeUnless { it == MaxSongs.Unlimited }?.toInt()
        activeBinder.stopRadio()
        player.playCollectionSelection(selected, limit, canPlay) {
            withContext(NzikDispatchers.DATA) {
                val candidates = displayedSongs.filterNot(Song::isUnmatched).map(playbackItem)
                player.excludeMediaItems(candidates, context)
            }
        }
    }
}

@UnstableApi
@Composable
@OptIn(ExperimentalAnimationApi::class)
private fun BoxScope.PlaylistShuffleAction(
    lazyListState: LazyListState,
    binder: PlayerServiceModern.Binder?,
    getSongs: () -> List<Song>,
    itemSelector: ItemSelector<Song>,
    playbackItem: (Song) -> MediaItem,
    isDragging: () -> Boolean,
) {
    val showFloatingIcon by rememberPreference(showFloatingIconKey, false)
    if (showFloatingIcon)
        FloatingActionsContainerWithScrollToTop(
            lazyListState = lazyListState,
            iconId = shuffleButtonIcon(),
            visible = !isDragging(),
            actionEnabled = binder != null && getSongs().any { !it.isUnmatched },
            onClick = {
                getSongs().let { songs ->
                    if (itemSelector.isActive && songs.isEmpty()) return@FloatingActionsContainerWithScrollToTop
                    val playableSongs = songs.filter { !it.isUnmatched }
                    if (playableSongs.isNotEmpty()) {
                        binder?.let {
                            Shuffler.play(it, playableSongs.map(playbackItem), onQueueApplied = it::triggerShuffleOkFlash)
                        }
                    } else {
                        Toaster.w(R.string.player_matching_required_message)
                    }
                }
            }
        )
}
