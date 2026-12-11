package app.n_zik.android.components.ui.screens.home

import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedback
import sh.calvin.reorderable.ReorderableLazyGridState

import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.core.database.ArtistListening
import app.n_zik.android.enums.ArtistSortBy
import app.n_zik.android.models.Artist
import app.n_zik.android.ui.components.tab.ItemSize
import app.n_zik.android.ui.items.ArtistItemPlaceholder
import app.n_zik.android.ui.styling.Typography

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
    if (displayedGrid == null) items(HomePlaceholderCount, key = { "loading_artist_$it" }) {
        ArtistItemPlaceholder(itemSize.size.dp, alternative = true)
    }
    items(displayedGrid.orEmpty(), key = { it.id }) { artist ->
        if (forceShimmer) {
            ArtistItemPlaceholder(itemSize.size.dp, alternative = true, title = artist.name)
            return@items
        }
        repairCover(artist)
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
