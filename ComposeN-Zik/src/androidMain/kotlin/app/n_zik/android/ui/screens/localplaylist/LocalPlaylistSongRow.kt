package app.n_zik.android.ui.screens.localplaylist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Indication
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState

import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.SongItem
import app.n_zik.android.components.playlist.playlistMembershipSwipeAction
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.PlaylistSongSortBy
import app.n_zik.android.enums.QueueSwipeAction
import app.n_zik.android.models.Song
import app.n_zik.android.playback.utils.asSmartShuffleRecommendation
import app.n_zik.android.ui.components.SwipeableQueueItem
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.withPodcastSourceFallback

@ExperimentalFoundationApi
@UnstableApi
@Composable
internal fun LazyItemScope.LocalPlaylistSongRow(
    song: Song,
    reorderingState: ReorderableLazyListState,
    canReorder: () -> Boolean,
    previewPlacement: ((Boolean) -> Unit)?,
    rippleIndication: Indication?,
    hapticFeedback: HapticFeedback,
    isRecommended: Boolean,
    podcastEpisodeFallback: String?,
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
                .animateItem()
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

            val sourceMediaItem = remember(song, podcastEpisodeFallback, isRecommended) {
                song.asMediaItem.withPodcastSourceFallback(podcastEpisodeFallback).asSmartShuffleRecommendation(isRecommended)
            }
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
                    sourceMediaItem = if (isRecommended) ({ sourceMediaItem }) else null,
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
