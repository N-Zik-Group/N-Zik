package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavController

import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.models.Song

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
        AnimatedVisibility(
            visible = showMyTop() && (myTopSongs.isNotEmpty() || forceShimmer || myTopPending),
            modifier = Modifier.animateItem(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            MyTopSection(
                showMyTop(), myTopSongs, navController, endPaddingValues,
                sectionTextModifier,
                itemInHorizontalGridWidth, forcePlaceholder = forceShimmer || myTopPending,
            )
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
        AnimatedVisibility(
            visible = showRewind && (rewindPlaylists.isNotEmpty() || forceShimmer || rewindPending),
            modifier = Modifier.animateItem(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            RewindSection(
                showRewind, rewindPlaylists, navController, endPaddingValues, sectionTextModifier,
                playlistThumbnailSizePx, playlistThumbnailSizeDp, disableScrollingText(),
                forcePlaceholder = forceShimmer || rewindPending,
            )
        }
    }
}
