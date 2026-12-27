package app.n_zik.android.feature.home.screen.album

import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import sh.calvin.reorderable.ReorderableLazyGridState

import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.data.database.tables.AlbumListening
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.models.Album
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.design.styling.Typography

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
    items(displayedGrid.orEmpty(), key = { it.id }, contentType = { "album" }) { album ->
        if (forceShimmer) {
            HomeAlbumGridPlaceholder(itemSize, album)
            return@items
        }
        if (!MediaVisibility.hidden && repairMissingCovers && album.thumbnailUrl == null) LaunchedEffect(album.id) {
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
