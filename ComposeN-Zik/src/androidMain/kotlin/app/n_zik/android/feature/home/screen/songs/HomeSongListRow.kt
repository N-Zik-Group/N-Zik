package app.n_zik.android.feature.home.screen.songs

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyGridState

import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongRowDownloads
import app.n_zik.android.design.items.rowLikeState
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.feature.home.screen.songs.overlays.HomeSongOverlaySlots
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.models.Song

@UnstableApi
@ExperimentalFoundationApi
@Composable
internal fun LazyGridItemScope.HomeSongListRow(
    song: Song,
    display: LibraryDisplay,
    index: Int,
    reorderableLazyGridState: ReorderableLazyGridState,
    builtInPlaylist: BuiltInPlaylist,
    sortBy: () -> SongSortBy,
    showUnmatchedWarning: () -> Boolean,
    canReorder: () -> Boolean,
    hapticFeedback: HapticFeedback,
    onReorderFinished: () -> Unit,
    isRecommended: () -> Boolean,
    source: BuiltInPlaylist,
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
        reorderableLazyGridState,
        key = song.id
    ) {
        val recommended = isRecommended()
        val mediaItem = remember(song, recommended, source) { song.homePlaybackItem(source, recommended) }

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
                    reserveDragHandle = { !display.isGrid && canReorder() },
                )
                SongItem(
                    song = song,
                    display = display,
                    isLiked = song.rowLikeState(),
                    observeLikeState = false,
                    observeStoredMetadata = false,
                    artistCredits = artistCredits(),
                    inPlaylist = inPlaylist(),
                    itemSelector = itemSelector,
                    navController = navController,
                    isRecommended = recommended,
                    sourceMediaItem = { mediaItem },
                    modifier = Modifier.animateItem(),
                    trailingContent = overlays.trailing,
                    thumbnailOverlay = overlays.thumbnail,
                    onClick = onClick,
                )
            }

            if (canReorder()) {
                Icon(
                    painter = painterResource(R.drawable.reorder),
                    contentDescription = stringResource(R.string.common_reorder_item_button, song.title),
                    tint = colorPalette().textSecondary,
                    modifier = Modifier
                        .align(if (display.isGrid) Alignment.TopEnd else Alignment.CenterEnd)
                        .draggableHandle(
                            onDragStarted = { hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress) },
                            onDragStopped = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReorderFinished()
                            }
                        )
                        .padding(14.dp)
                        .size(20.dp)
                )
            }
        }
    }
}

/** Grid positions also include headers and folders. Only song keys can participate in a move. */
internal fun MutableList<Song>.moveHomeSong(fromKey: Any, toKey: Any) {
    if (fromKey == toKey) return
    val from = indexOfFirst { it.id == fromKey }
    val to = indexOfFirst { it.id == toKey }
    if (from >= 0 && to >= 0) add(to, removeAt(from))
}
