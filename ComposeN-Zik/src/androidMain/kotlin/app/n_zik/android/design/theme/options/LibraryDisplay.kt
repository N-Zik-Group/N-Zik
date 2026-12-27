package app.n_zik.android.design.theme.options

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.styling.Dimensions

/** List density and grid mode are independent from each surface's saved grid size. */
enum class LibraryDisplay(val artworkSize: Dp) {
    GRID(Dp.Unspecified),
    COMPACT(40.dp),
    STANDARD(Dimensions.thumbnails.song),
    DETAILED(80.dp);

    val isGrid: Boolean get() = this == GRID
}

/** One menu for all surfaces. Existing library profiles still store layout and grid size separately. */
enum class DisplayPreset(
    val layout: LibraryDisplay,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    val gridSize: HomeItemSize? = null,
) {
    GRID_SMALL(LibraryDisplay.GRID, R.string.library_display_grid_small, R.drawable.display_grid_small, HomeItemSize.SMALL),
    GRID_MEDIUM(LibraryDisplay.GRID, R.string.library_display_grid_medium, R.drawable.display_grid_medium, HomeItemSize.MEDIUM),
    GRID_LARGE(LibraryDisplay.GRID, R.string.library_display_grid_large, R.drawable.sort_grid, HomeItemSize.BIG),
    LIST_COMPACT(LibraryDisplay.COMPACT, R.string.library_display_list_compact, R.drawable.display_list_compact),
    LIST_STANDARD(LibraryDisplay.STANDARD, R.string.library_display_list_standard, R.drawable.display_list_standard),
    LIST_DETAILED(LibraryDisplay.DETAILED, R.string.library_display_list_detailed, R.drawable.display_list_detailed);

    val artworkSize: Dp get() = gridSize?.dp ?: layout.artworkSize

    companion object {
        fun from(layout: LibraryDisplay, size: HomeItemSize): DisplayPreset =
            entries.first { it.layout == layout && (!layout.isGrid || it.gridSize == size) }
    }
}
