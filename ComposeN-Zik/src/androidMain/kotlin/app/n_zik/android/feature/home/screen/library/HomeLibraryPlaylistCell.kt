package app.n_zik.android.feature.home.screen.library

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyGridState
import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.data.database.tables.PlaylistListening
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.styling.uiRoundnessShape

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LazyGridItemScope.HomeLibraryPlaylistCell(
    preview: PlaylistPreview,
    reorderableLazyGridState: ReorderableLazyGridState,
    itemSize: ItemSize,
    gridReady: Boolean,
    canReorderPlaylists: () -> Boolean,
    hapticFeedback: HapticFeedback,
    onReorderFinished: () -> Unit,
    itemSelector: ItemSelector<PlaylistPreview>,
    disableScrollingText: () -> Boolean,
    showDeviceBadge: () -> Boolean,
    sortBy: () -> PlaylistSortBy,
    listeningTotal: () -> PlaylistListening?,
    onOpenPlaylist: () -> Unit,
    onLongClick: () -> Unit,
) {
    ReorderableItem(
        reorderableLazyGridState,
        key = preview.playlist.id
    ) { isDraggingItem ->
        Box {
            if ((gridReady || isDraggingItem) && canReorderPlaylists()) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .align(Alignment.TopEnd)
                        .zIndex(2f)
                        .draggableHandle(
                            onDragStarted = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragStopped = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (canReorderPlaylists()) onReorderFinished()
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.reorder),
                        contentDescription = stringResource(R.string.common_reorder_item_button, preview.playlist.name),
                        modifier = Modifier.size(24.dp),
                        tint = if (isDraggingItem) colorPalette().accent else colorPalette().textDisabled
                    )
                }
            }

            val selected = if (itemSelector.isActive) {
                itemSelector.isSelected(preview) { it.playlist.id }
            } else null
            PlaylistItem(
                playlist = preview,
                thumbnailSizeDp = itemSize.artworkSize,
                alternative = itemSize.isGrid,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = if (!itemSize.isGrid && canReorderPlaylists()) 48.dp else 0.dp)
                    .clip(uiRoundnessShape())
                    .playlistSelectionSemantics(selected)
                    .combinedClickable(
                        enabled = gridReady,
                        onClick = {
                            if (itemSelector.isActive) {
                                itemSelector.toggle(preview) { it.playlist.id }
                            } else {
                                onOpenPlaylist()
                            }
                        },
                        onLongClick = onLongClick,
                    ),
                disableScrollingText = disableScrollingText(),
                isYoutubePlaylist = preview.playlist.isYoutubePlaylist,
                listDetails = if (itemSize.isGrid) null else ({
                    HomeLibraryPlaylistDetails(showDeviceBadge(), sortBy(), listeningTotal)
                }),
                thumbnailOverlay = {
                    HomeLibraryPlaylistOverlay(
                        isGrid = itemSize.isGrid,
                        showDeviceBadge = showDeviceBadge(),
                        selected = selected,
                        sortBy = sortBy(),
                        songCount = preview.songCount,
                        listeningTotal = listeningTotal,
                    )
                }
            )
        }
    }
}
