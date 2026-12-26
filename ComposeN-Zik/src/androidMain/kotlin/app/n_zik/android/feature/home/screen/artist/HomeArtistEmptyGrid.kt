package app.n_zik.android.feature.home.screen.artist

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp

import app.n_zik.android.feature.home.screen.HomeCollectionEmptyGrid

@Composable
internal fun HomeArtistEmptyGrid(
    showEmptyGrid: Boolean,
    scrollContentInsetProvider: () -> Dp,
    headerOffsetPx: () -> Float,
    isFilterBlank: () -> Boolean,
) {
    HomeCollectionEmptyGrid(showEmptyGrid, scrollContentInsetProvider, headerOffsetPx, isFilterBlank)
}
