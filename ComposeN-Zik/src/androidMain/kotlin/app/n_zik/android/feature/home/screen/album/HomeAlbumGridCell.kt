package app.n_zik.android.feature.home.screen.album

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyGridState
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.models.Album
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.design.styling.Typography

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
                    title = album.title.orEmpty(),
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
                itemSize = itemSize,
                reserveHandle = canReorder() && !itemSize.isGrid,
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
