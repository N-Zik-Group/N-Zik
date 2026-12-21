package app.n_zik.android.ui.screens.localplaylist.tracks

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.R
import app.n_zik.android.components.glass.feedback.glassGlobalIndication
import app.n_zik.android.components.menu.actions.PlayNext
import app.n_zik.android.components.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.components.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.components.playlist.PositionLock
import app.n_zik.android.components.playlist.rememberPlaylistDownloadStates
import app.n_zik.android.components.playlist.removeStoredPlaylistSongs
import app.n_zik.android.components.settings.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.components.tab.controls.ItemSelector
import app.n_zik.android.components.tab.controls.Search
import app.n_zik.android.components.tab.toolbar.Button
import app.n_zik.android.components.ui.collection.CollectionFavoritesKind
import app.n_zik.android.components.ui.collection.rememberCollectionFavoritesButton
import app.n_zik.android.components.ui.icons.shuffleButtonIcon
import app.n_zik.android.components.ui.loading.rememberShimmerRows
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.core.database.PlaylistLinkKind
import app.n_zik.android.core.database.PlaylistStateManager
import app.n_zik.android.core.database.playlistLinkKind
import app.n_zik.android.core.metadata.cleanPrefix
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.settings.getEnum
import app.n_zik.android.core.settings.maxSongsInQueueKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.queueSwipeLeftActionKey
import app.n_zik.android.core.settings.queueSwipeRightActionKey
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.showFloatingIconKey
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.download.utils.startPlaylistRowDownload
import app.n_zik.android.enums.media.DownloadedStateMedia
import app.n_zik.android.enums.library.MaxSongs
import app.n_zik.android.enums.library.PlaylistSongSortBy
import app.n_zik.android.enums.player.QueueSwipeAction
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.listentogether.listenTogetherGuestLock
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.ui.items.Playlist
import app.n_zik.android.ui.screens.localplaylist.actions.PlaylistSongsSort
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.player.excludeMediaItems
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.player.enqueueFromSwipe
import app.n_zik.android.utils.player.playCollectionSelection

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
    var trackPlaybackRequest by remember(playlistId) { mutableStateOf<Job?>(null) }
    fun canReorderTracks() = playlist.allowsTrackReorder() && !onDeviceOnly && !positionLock.isLocked() &&
        sort.sortBy == PlaylistSongSortBy.Custom && sort.sortOrder == SortOrder.Ascending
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
    val favoriteMediaItems = if (itemSelector.isActive) {
        val favoriteTargets = getSongs().mapTo(HashSet(), Song::id)
        favoriteItems.filter { it.mediaId in favoriteTargets }
    } else favoriteItems
    val collectionFavorites = rememberCollectionFavoritesButton(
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
    val playlistStatesMap by remember(songIds) {
        PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    // Download state cache
    val (downloadsMapState, downloadStatesMap) = rememberPlaylistDownloadStates(songIds)

    // Hoisted swipe action preferences
    val queueSwipeLeftAction by rememberPreference(queueSwipeLeftActionKey, QueueSwipeAction.RemoveFromQueue)
    val queueSwipeRightAction by rememberPreference(queueSwipeRightActionKey, QueueSwipeAction.PlayNext)

    Box(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
                .fillMaxWidth()
    ) {
        CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
        val displayedSongs = if (onDeviceOnly) itemsOnDisplay().filter { it.isLocal } else itemsOnDisplay()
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
                showSearchEmpty = query.isNotBlank() && songProjectionReady && itemsOnDisplay().isEmpty(),
                showPlaylistEmpty = !forceShimmer && songProjectionReady && query.isBlank() && displayedSongs.isEmpty(),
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
                    !onDeviceOnly && query.isBlank() && !positionLock.isLocked() &&
                        sort.sortBy == PlaylistSongSortBy.Custom && sort.sortOrder == SortOrder.Ascending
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
                    val target = playlist
                    val owner = ProfileWorkOwner.capture(context)
                    if (target != null && owner != null) coroutineScope.launch(NzikDispatchers.DATA) {
                        val result = removeStoredPlaylistSongs(target, listOf(song.id), owner)
                        if (!ProfileWorkOwner.isBound(context, owner)) return@launch
                        if (result.failed > 0) Toaster.e(R.string.playlist_remove_songs_failed)
                        else if (result.removed > 0) Toaster.s(
                            "${context.resources.getString(R.string.common_delete_success)} \"${cleanPrefix(song.title)}\""
                        )
                    }
                },
                onDownload = { song -> startPlaylistRowDownload(context, song.asMediaItem) },
                onEnqueue = { sourceMediaItem -> binder?.player?.enqueueFromSwipe(sourceMediaItem, context) },
                onClick = onTrackClick@ { song ->
                    if (itemSelector.isActive) {
                        search.hideIfEmpty()
                        return@onTrackClick
                    }
                    if (song.isUnmatched) {
                        Toaster.w(R.string.player_matching_required_message)
                    } else {
                        val activeBinder = binder ?: return@onTrackClick
                        val owner = profileOwner ?: return@onTrackClick
                        val selected = playbackItem(song)
                        val player = activeBinder.player
                        val canPlay = {
                            activeBinder.player === player && !listenTogetherGuestLock.value &&
                                ProfileWorkOwner.isBound(context, owner)
                        }
                        trackPlaybackRequest?.cancel()
                        trackPlaybackRequest = coroutineScope.launch(NzikDispatchers.UI) {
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

                        search.hideIfEmpty()
                    }
                },
            )
        }
        } // CompositionLocalProvider

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)

        val showFloatingIcon by rememberPreference(showFloatingIconKey, false)
        if ( showFloatingIcon )
            FloatingActionsContainerWithScrollToTop(
                lazyListState = lazyListState,
                // Issue #866 (gh-866): app-wide shuffle confirmation flash.
                iconId = shuffleButtonIcon(),
                visible = !reorderingState.isAnyItemDragging,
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
}
