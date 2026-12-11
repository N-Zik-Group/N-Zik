package app.n_zik.android.components.ui.screens.home

import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import sh.calvin.reorderable.ReorderableLazyGridState

import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.core.database.AlbumListening
import app.n_zik.android.core.database.Database
import app.n_zik.android.enums.AlbumSortBy
import app.n_zik.android.models.Album
import app.n_zik.android.ui.components.tab.ItemSize
import app.n_zik.android.ui.styling.Typography

internal fun LazyGridScope.homeAlbumGridItems(
    displayedGrid: List<Album>?,
    itemSize: ItemSize,
    forceShimmer: Boolean,
    repairMissingCovers: Boolean,
    attemptedCovers: MutableSet<String>,
    reorderableLazyGridState: ReorderableLazyGridState,
    gridReady: Boolean,
    canReorder: () -> Boolean,
    hapticFeedback: HapticFeedback,
    onReorderFinished: () -> Unit,
    itemSelector: ItemSelector<Album>,
    disableScrollingText: () -> Boolean,
    sortBy: () -> AlbumSortBy,
    listeningTotal: (String) -> AlbumListening?,
    typography: Typography,
    onOpenAlbum: (Album) -> Unit,
    onLongClick: (Album) -> Unit,
) {
    if (displayedGrid == null) items(HomePlaceholderCount, key = { "loading_album_$it" }) {
        HomeAlbumGridPlaceholder(itemSize.size.dp)
    }
    items(displayedGrid.orEmpty(), key = { it.id }) { album ->
        if (forceShimmer) {
            HomeAlbumGridPlaceholder(itemSize.size.dp, album)
            return@items
        }
        if (repairMissingCovers && album.thumbnailUrl == null) LaunchedEffect(album.id) {
            val id = album.id
            if (attemptedCovers.add(id)) Database.asyncTransaction {
                songAlbumMapTable.mostCommonCover(id)?.let { url ->
                    albumTable.fillMissingCover(id, url)
                }
            }
        }
        HomeAlbumGridCell(
            album = album,
            reorderableLazyGridState = reorderableLazyGridState,
            itemSize = itemSize,
            gridReady = gridReady,
            canReorder = canReorder,
            hapticFeedback = hapticFeedback,
            onReorderFinished = onReorderFinished,
            itemSelector = itemSelector,
            disableScrollingText = disableScrollingText,
            sortBy = sortBy,
            playCount = { listeningTotal(album.id)?.playCount ?: 0 },
            playTimeMs = { listeningTotal(album.id)?.totalPlayTimeMs ?: 0L },
            typography = typography,
            onClick = {
                if (itemSelector.isActive) {
                    itemSelector.toggle(album, Album::id)
                } else {
                    onOpenAlbum(album)
                }
            },
            onLongClick = { onLongClick(album) },
        )
    }
}
