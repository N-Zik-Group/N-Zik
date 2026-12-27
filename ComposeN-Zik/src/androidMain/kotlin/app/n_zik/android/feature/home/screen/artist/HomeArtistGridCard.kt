@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.home.screen.artist

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.feature.home.screen.CollectionSelection
import app.n_zik.android.feature.home.screen.CollectionStatistic
import app.n_zik.android.R
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.models.Artist
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.formatting.formatAsTime

@Composable
internal fun BoxScope.HomeArtistGridCard(
    artist: Artist,
    itemSize: ItemSize,
    reserveHandle: Boolean,
    gridReady: Boolean,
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
    ArtistItem(
        artist = artist,
        thumbnailSizeDp = itemSize.artworkSize,
        alternative = itemSize.isGrid,
        bookmarkState = when {
            artist.dislikedAt != null -> false
            artist.bookmarkedAt != null -> true
            else -> null
        },
        observeBookmarkState = false,
        modifier = Modifier.padding(end = if (reserveHandle) 48.dp else 0.dp).clip(uiRoundnessShape()).combinedClickable(
            enabled = gridReady,
            onClick = onClick,
            onLongClick = onLongClick
        ),
        disableScrollingText = disableScrollingText(),
        isYoutubeArtist = showYouTubeOrigin() && artist.isYoutubeArtist,
        thumbnailOverlay = {
            if( itemSelector.isActive ) {
                key(itemSelector.size) {
                    val checked = itemSelector.isSelected(artist, Artist::id)
                    CollectionSelection(checked)
                }
            } else if (sortBy() == ArtistSortBy.PlayCount) {
                CollectionStatistic(playCount().toString(), typography, artistThumbnailShape())
            } else if (sortBy() == ArtistSortBy.ListeningTime) {
                CollectionStatistic(formatAsTime(playTimeMs()), typography, artistThumbnailShape())
            }
        }
    )
}

@Composable
internal fun BoxScope.HomeArtistReorderHandle(
    isDraggingItem: Boolean,
    title: String,
    dragHandle: @Composable (Modifier) -> Modifier,
) {
    Box(
        modifier = dragHandle(
            Modifier
                .size(48.dp)
                .align(Alignment.TopEnd)
                .zIndex(2f)
        ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.reorder),
            contentDescription = stringResource(R.string.common_reorder_item_button, title),
            modifier = Modifier.size(24.dp),
            tint = if (isDraggingItem) colorPalette().accent else colorPalette().textDisabled
        )
    }
}
