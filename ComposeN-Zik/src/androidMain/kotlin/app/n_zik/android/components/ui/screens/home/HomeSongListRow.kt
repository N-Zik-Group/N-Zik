package app.n_zik.android.components.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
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
import app.n_zik.android.components.SongRowDownloads
import app.n_zik.android.components.rowLikeState
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.enums.BuiltInPlaylist
import app.n_zik.android.enums.PlaylistSwipeAction
import app.n_zik.android.enums.SongSortBy
import app.n_zik.android.models.Info
import app.n_zik.android.models.Song
import app.n_zik.android.playback.utils.asSmartShuffleRecommendation
import app.n_zik.android.ui.components.SwipeablePlaylistItem
import app.n_zik.android.utils.asMediaItem

@UnstableApi
@ExperimentalFoundationApi
@Composable
internal fun LazyItemScope.HomeSongListRow(
    song: Song,
    index: Int,
    reorderableLazyListState: ReorderableLazyListState,
    builtInPlaylist: BuiltInPlaylist,
    sortBy: () -> SongSortBy,
    showUnmatchedWarning: () -> Boolean,
    canReorder: () -> Boolean,
    hapticFeedback: HapticFeedback,
    onReorderFinished: () -> Unit,
    isRecommended: () -> Boolean,
    downloads: SongRowDownloads,
    isCached: () -> Boolean,
    playlistSwipeLeftAction: PlaylistSwipeAction,
    playlistSwipeRightAction: PlaylistSwipeAction,
    itemSelector: ItemSelector<Song>,
    navController: NavController,
    artistCredits: () -> List<Info>,
    inPlaylist: () -> Boolean,
    onPlayNext: (MediaItem) -> Unit,
    onDownload: (MediaItem) -> Unit,
    onEnqueue: (MediaItem) -> Unit,
    onClick: () -> Unit,
) {
    ReorderableItem(
        reorderableLazyListState,
        key = song.id
    ) {
        val recommended = isRecommended()
        val mediaItem = remember(song, recommended) { song.asMediaItem.asSmartShuffleRecommendation(recommended) }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f)
        ) {
            SwipeablePlaylistItem(
                mediaItem = mediaItem,
                onPlayNext = { onPlayNext(mediaItem) },
                onDownload = { onDownload(mediaItem) },
                onEnqueue = { onEnqueue(mediaItem) },
                downloadStateParam = downloads.rawState(mediaItem.mediaId),
                downloadedStateMediaParam = downloads.mediaState(mediaItem.mediaId, isCached()),
                swipeLeftActionParam = playlistSwipeLeftAction,
                swipeRightActionParam = playlistSwipeRightAction,
            ) {
                val overlays = HomeSongOverlaySlots(
                    song = song,
                    index = index,
                    builtInPlaylist = builtInPlaylist,
                    sortBy = sortBy,
                    showUnmatchedWarning = showUnmatchedWarning,
                    reserveDragHandle = canReorder,
                )
                SongItem(
                    song = song,
                    isLiked = song.rowLikeState(),
                    observeLikeState = false,
                    observeStoredMetadata = false,
                    artistCredits = artistCredits(),
                    inPlaylist = inPlaylist(),
                    itemSelector = itemSelector,
                    navController = navController,
                    isRecommended = recommended,
                    sourceMediaItem = if (recommended) ({ mediaItem }) else null,
                    modifier = Modifier.animateItem(),
                    trailingContent = overlays.trailing,
                    thumbnailOverlay = overlays.thumbnail,
                    onClick = onClick,
                )
            }

            if (canReorder()) {
                Icon(
                    painter = painterResource(R.drawable.reorder),
                    contentDescription = null,
                    tint = colorPalette().textSecondary,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .draggableHandle(
                            onDragStarted = { hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress) },
                            onDragStopped = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReorderFinished()
                            }
                        )
                        .padding(end = 12.dp)
                        .size(20.dp)
                )
            }
        }
    }
}
