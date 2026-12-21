package app.n_zik.android.components.ui.screens.home.album

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyGridState
import app.n_zik.android.components.tab.controls.ItemSelector
import app.n_zik.android.enums.library.AlbumSortBy
import app.n_zik.android.models.Album
import app.n_zik.android.components.tab.controls.ItemSize
import app.n_zik.android.ui.styling.Typography

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LazyGridItemScope.HomeAlbumGridCell(
    album: Album,
    reorderableLazyGridState: ReorderableLazyGridState,
    itemSize: ItemSize,
    gridReady: Boolean,
    canReorder: () -> Boolean,
    hapticFeedback: HapticFeedback,
    onReorderFinished: () -> Unit,
    itemSelector: ItemSelector<Album>,
    disableScrollingText: () -> Boolean,
    sortBy: () -> AlbumSortBy,
    playCount: () -> Int,
    playTimeMs: () -> Long,
    typography: Typography,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    ReorderableItem(
        reorderableLazyGridState,
        key = album.id
    ) { isDraggingItem ->
        Box {
            if (canReorder()) {
                HomeAlbumReorderHandle(
                    isDraggingItem = isDraggingItem,
                    modifier = Modifier
                        .draggableHandle(
                            onDragStarted = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragStopped = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReorderFinished()
                            }
                        ),
                )
            }

            HomeAlbumGridCard(
                album = album,
                thumbnailSizeDp = itemSize.size.dp,
                thumbnailSizePx = itemSize.size.px,
                gridReady = gridReady,
                itemSelector = itemSelector,
                disableScrollingText = disableScrollingText,
                sortBy = sortBy,
                playCount = playCount,
                playTimeMs = playTimeMs,
                typography = typography,
                onClick = onClick,
                onLongClick = onLongClick,
            )
        }
    }
}
