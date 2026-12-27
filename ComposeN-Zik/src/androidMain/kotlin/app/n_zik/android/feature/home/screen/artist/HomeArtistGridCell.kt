package app.n_zik.android.feature.home.screen.artist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyGridState
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.models.Artist
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.design.styling.Typography

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LazyGridItemScope.HomeArtistGridCell(
    artist: Artist,
    reorderableLazyGridState: ReorderableLazyGridState,
    itemSize: ItemSize,
    gridReady: Boolean,
    canReorder: () -> Boolean,
    hapticFeedback: HapticFeedback,
    onReorderFinished: () -> Unit,
    itemSelector: ItemSelector<Artist>,
    disableScrollingText: () -> Boolean,
    sortBy: () -> ArtistSortBy,
    playCount: () -> Int,
    playTimeMs: () -> Long,
    typography: Typography,
    showYouTubeOrigin: () -> Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    ReorderableItem(
        reorderableLazyGridState,
        key = artist.id
    ) { isDraggingItem ->
        Box {
            if (canReorder()) {
                HomeArtistReorderHandle(isDraggingItem, artist.name.orEmpty()) { modifier ->
                    modifier.draggableHandle(
                        onDragStarted = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragStopped = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onReorderFinished()
                        }
                    )
                }
            }

            HomeArtistGridCard(
                artist = artist,
                itemSize = itemSize,
                reserveHandle = canReorder() && !itemSize.isGrid,
                gridReady = gridReady,
                itemSelector = itemSelector,
                disableScrollingText = disableScrollingText,
                sortBy = sortBy,
                playCount = playCount,
                playTimeMs = playTimeMs,
                typography = typography,
                showYouTubeOrigin = showYouTubeOrigin,
                onClick = onClick,
                onLongClick = onLongClick,
            )
        }
    }
}
