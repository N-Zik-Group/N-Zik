package app.n_zik.android.components.ui.screens.home.feed.sections

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavController

import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.components.ui.screens.home.loading.ShelfSlots

internal fun LazyListScope.myTopQuickPicksItem(
    showMyTop: () -> Boolean,
    myTopSongs: List<Song>,
    myTopPending: Boolean,
    forceShimmer: Boolean,
    navController: NavController,
    endPaddingValues: PaddingValues,
    sectionTextModifier: Modifier,
    itemInHorizontalGridWidth: Dp,
) {
    item(key = "my_top") {
        if (showMyTop()) {
            ShelfSlots(forceShimmer || myTopPending, empty = myTopSongs.isEmpty()) { slots ->
                MyTopSection(
                    showMyTop(), myTopSongs, navController, endPaddingValues,
                    sectionTextModifier,
                    itemInHorizontalGridWidth, forcePlaceholder = slots,
                )
            }
        }
    }
}

internal fun LazyListScope.rewindQuickPicksItem(
    showRewind: Boolean,
    rewindPlaylists: List<PlaylistPreview>,
    rewindPending: Boolean,
    forceShimmer: Boolean,
    navController: NavController,
    endPaddingValues: PaddingValues,
    sectionTextModifier: Modifier,
    playlistThumbnailSizePx: Int,
    playlistThumbnailSizeDp: Dp,
    disableScrollingText: () -> Boolean,
) {
    item(key = "rewind") {
        if (showRewind) {
            ShelfSlots(forceShimmer || rewindPending, empty = rewindPlaylists.isEmpty()) { slots ->
                RewindSection(
                    showRewind, rewindPlaylists, navController, endPaddingValues, sectionTextModifier,
                    playlistThumbnailSizePx, playlistThumbnailSizeDp, disableScrollingText(),
                    forcePlaceholder = slots,
                )
            }
        }
    }
}
