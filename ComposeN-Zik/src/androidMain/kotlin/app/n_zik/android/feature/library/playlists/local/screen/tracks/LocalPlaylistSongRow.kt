package app.n_zik.android.feature.library.playlists.local.screen.tracks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Indication
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import app.n_zik.android.R
import app.n_zik.android.feature.library.playlists.components.playlistMembershipSwipeAction
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.swipe.SwipeableQueueItem
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.items.FullSongListPlaceholderCount
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.SongItemPlaceholders
import app.n_zik.android.design.styling.colorPalette

@ExperimentalFoundationApi
@UnstableApi
@Composable
internal fun LazyItemScope.LocalPlaylistSongRow(
    rowModifier: Modifier,
    song: Song,
    reorderingState: ReorderableLazyListState,
    canReorder: () -> Boolean,
    previewPlacement: ((Boolean) -> Unit)?,
    rippleIndication: Indication?,
    hapticFeedback: HapticFeedback,
    isRecommended: Boolean,
    podcastEpisodeFallback: String?,
    playbackItem: (Song) -> MediaItem,
    membershipEditable: Boolean,
    queueSwipeLeftAction: () -> QueueSwipeAction,
    queueSwipeRightAction: () -> QueueSwipeAction,
    downloadState: () -> Int,
    downloadedState: () -> DownloadedStateMedia,
    likeState: () -> Boolean?,
    playlistState: () -> Boolean?,
    itemSelector: ItemSelector<Song>,
    navController: NavController,
    showUnmatched: Boolean,
    reserveDragAnchor: () -> Boolean,
    sortBy: () -> PlaylistSongSortBy,
    onPlayNext: (MediaItem) -> Unit,
    onRemoveFromQueue: () -> Unit,
    onDownload: () -> Unit,
    onEnqueue: (MediaItem) -> Unit,
    onClick: () -> Unit,
) {
    ReorderableItem(reorderingState, key = song.id) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .animateItem(fadeInSpec = null).then(rowModifier)
                .zIndex(2f)
                .then(if (previewPlacement != null) {
                    Modifier.onGloballyPositioned { previewPlacement(it.size.height > 0) }
                } else Modifier),
        ) {
            if (canReorder()) {
                Box(
                    modifier = Modifier
                        .padding(end = 16.dp)
                        .size(24.dp)
                        .zIndex(2f)
                        .align(Alignment.CenterEnd),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(
                        icon = R.drawable.reorder,
                        color = colorPalette().textDisabled,
                        indication = rippleIndication,
                        onClick = {},
                        modifier = Modifier.draggableHandle(
                            onDragStarted = { hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress) },
                        ),
                    )
                }
            }

            val sourceMediaItem = remember(song, playbackItem, isRecommended) { playbackItem(song) }
            SwipeableQueueItem(
                mediaItem = sourceMediaItem,
                onPlayNext = { onPlayNext(sourceMediaItem) },
                onRemoveFromQueue = onRemoveFromQueue,
                onDownload = onDownload,
                onEnqueue = { onEnqueue(sourceMediaItem) },
                downloadStateParam = downloadState(),
                downloadedStateMediaParam = downloadedState(),
                swipeLeftActionParam = playlistMembershipSwipeAction(membershipEditable && !isRecommended, queueSwipeLeftAction()),
                swipeRightActionParam = playlistMembershipSwipeAction(membershipEditable && !isRecommended, queueSwipeRightAction()),
            ) {
                SongItem(
                    song = song,
                    observeStoredMetadata = false,
                    isLiked = likeState(),
                    inPlaylist = playlistState(),
                    itemSelector = itemSelector,
                    navController = navController,
                    podcastBrowseId = song.podcastBrowseId ?: podcastEpisodeFallback,
                    isRecommended = isRecommended,
                    sourceMediaItem = { sourceMediaItem },
                    trailingContent = {
                        LocalPlaylistRowTrailing(
                            showUnmatched = showUnmatched,
                            reserveDragAnchor = reserveDragAnchor(),
                        )
                    },
                    thumbnailOverlay = { LocalPlaylistRowThumbnailOverlay(song, sortBy()) },
                    onClick = onClick,
                )
            }
        }
    }
}

@ExperimentalFoundationApi
@UnstableApi
internal fun LazyListScope.localPlaylistSongRows(
    rowFade: ShimmerRows,
    rowModifier: Modifier,
    displayedSongs: List<Song>,
    showSearchEmpty: Boolean,
    showPlaylistEmpty: Boolean,
    songProjectionReady: Boolean,
    forceShimmer: Boolean,
    recommendationIds: Set<String>,
    reorderingState: ReorderableLazyListState,
    canReorder: () -> Boolean,
    preview: ThemePreviewSession?,
    rippleIndication: Indication?,
    hapticFeedback: HapticFeedback,
    podcastEpisodeFallback: String?,
    playbackItem: (Song) -> MediaItem,
    membershipEditable: Boolean,
    queueSwipeLeftAction: () -> QueueSwipeAction,
    queueSwipeRightAction: () -> QueueSwipeAction,
    downloadState: (String) -> Int,
    downloadedState: (String) -> DownloadedStateMedia,
    likeState: (String) -> Boolean?,
    playlistState: (String) -> Boolean?,
    itemSelector: ItemSelector<Song>,
    navController: NavController,
    reserveDragAnchor: () -> Boolean,
    sortBy: () -> PlaylistSongSortBy,
    onPlayNext: (MediaItem) -> Unit,
    onRemoveFromQueue: (Song) -> Unit,
    onDownload: (Song) -> Unit,
    onEnqueue: (MediaItem) -> Unit,
    onClick: (Song) -> Unit,
) {
    if (showSearchEmpty) {
        item(key = "search_no_results") {
            SearchEmptySpace(fillRemainingViewport = true)
        }
    }
    if (showPlaylistEmpty) {
        item(key = "empty_playlist") {
            SearchNoResults(modifier = rowModifier, fillRemainingViewport = true, text = stringResource(R.string.playlist_empty_no_songs))
        }
    }
    if (displayedSongs.needsLoadingPlaceholders(songProjectionReady)) {
        item(key = "loading_songs") { LazyShimmer(rowFade) { SongItemPlaceholders(count = FullSongListPlaceholderCount) } }
    }
    itemsIndexed(
        items = displayedSongs,
        key = { _, song -> song.id },
        contentType = { _, song -> song },
    ) { index, song ->
        if (forceShimmer) {
            LazyShimmer(rowFade) { SongItemPlaceholder(title = song.title, artist = song.artistsText, onDevice = song.isLocal) }
            return@itemsIndexed
        }
        val isRecommended = song.id in recommendationIds
        LocalPlaylistSongRow(
            rowModifier = rowModifier,
            song = song,
            reorderingState = reorderingState,
            canReorder = canReorder,
            previewPlacement = if (preview != null && index == 0) {
                { placed -> preview.previewRowsPlaced.value = placed }
            } else null,
            rippleIndication = rippleIndication,
            hapticFeedback = hapticFeedback,
            isRecommended = isRecommended,
            podcastEpisodeFallback = podcastEpisodeFallback,
            playbackItem = playbackItem,
            membershipEditable = membershipEditable,
            queueSwipeLeftAction = queueSwipeLeftAction,
            queueSwipeRightAction = queueSwipeRightAction,
            downloadState = { downloadState(song.id) },
            downloadedState = { downloadedState(song.id) },
            likeState = { likeState(song.id) },
            playlistState = { playlistState(song.id) },
            itemSelector = itemSelector,
            navController = navController,
            showUnmatched = preview == null && song.isUnmatched,
            reserveDragAnchor = reserveDragAnchor,
            sortBy = sortBy,
            onPlayNext = { sourceMediaItem ->
                if (song.isUnmatched) Toaster.w(R.string.player_matching_required_message)
                else onPlayNext(sourceMediaItem)
            },
            onRemoveFromQueue = {
                if (membershipEditable && !isRecommended) onRemoveFromQueue(song)
            },
            onDownload = { onDownload(song) },
            onEnqueue = { sourceMediaItem ->
                if (song.isUnmatched) Toaster.w(R.string.player_matching_required_message)
                else onEnqueue(sourceMediaItem)
            },
            onClick = { onClick(song) },
        )
    }
}
