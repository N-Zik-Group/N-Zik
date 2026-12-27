package app.n_zik.android.feature.home.screen.artist

import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedback
import sh.calvin.reorderable.ReorderableLazyGridState

import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.data.database.tables.ArtistListening
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.models.Artist
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.design.items.ArtistItemPlaceholder
import app.n_zik.android.design.styling.Typography

internal fun LazyGridScope.homeArtistGridItems(
    displayedGrid: List<Artist>?,
    itemSize: ItemSize,
    forceShimmer: Boolean,
    repairCover: @Composable (Artist) -> Unit,
    reorderableLazyGridState: ReorderableLazyGridState,
    gridReady: Boolean,
    canReorder: () -> Boolean,
    hapticFeedback: HapticFeedback,
    onReorderFinished: () -> Unit,
    itemSelector: ItemSelector<Artist>,
    disableScrollingText: () -> Boolean,
    sortBy: () -> ArtistSortBy,
    listeningTotal: (String) -> ArtistListening?,
    typography: Typography,
    showYouTubeOrigin: () -> Boolean,
    onOpenArtist: (Artist) -> Unit,
    onLongClick: (Artist) -> Unit,
) {
    items(displayedGrid.orEmpty(), key = { it.id }, contentType = { "artist" }) { artist ->
        if (forceShimmer) {
            ArtistItemPlaceholder(itemSize.artworkSize, alternative = itemSize.isGrid, title = artist.name)
            return@items
        }
        if (!MediaVisibility.hidden) repairCover(artist)
        HomeArtistGridCell(
            artist = artist,
            reorderableLazyGridState = reorderableLazyGridState,
            itemSize = itemSize,
            gridReady = gridReady,
            canReorder = canReorder,
            hapticFeedback = hapticFeedback,
            onReorderFinished = onReorderFinished,
            itemSelector = itemSelector,
            disableScrollingText = disableScrollingText,
            sortBy = sortBy,
            playCount = { listeningTotal(artist.id)?.playCount ?: 0 },
            playTimeMs = { listeningTotal(artist.id)?.totalPlayTimeMs ?: 0L },
            typography = typography,
            showYouTubeOrigin = showYouTubeOrigin,
            onClick = {
                if (itemSelector.isActive) {
                    itemSelector.toggle(artist, Artist::id)
                } else {
                    onOpenArtist(artist)
                }
            },
            onLongClick = { onLongClick(artist) },
        )
    }
}
