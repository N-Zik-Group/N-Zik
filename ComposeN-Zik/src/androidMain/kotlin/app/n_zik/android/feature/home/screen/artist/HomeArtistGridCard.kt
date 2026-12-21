@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.home.screen.artist

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

import app.n_zik.android.R
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.models.Artist
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.core.formatting.formatAsTime
import app.n_zik.android.design.helpers.ui.semiBold

@Composable
internal fun BoxScope.HomeArtistGridCard(
    artist: Artist,
    thumbnailSizeDp: Dp,
    thumbnailSizePx: Int,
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
        thumbnailSizeDp = thumbnailSizeDp,
        thumbnailSizePx = thumbnailSizePx,
        alternative = true,
        bookmarkState = when {
            artist.dislikedAt != null -> false
            artist.bookmarkedAt != null -> true
            else -> null
        },
        observeBookmarkState = false,
        modifier = Modifier.clip(uiRoundnessShape()).combinedClickable(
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
                    Icon(
                        painter = painterResource(if (checked) R.drawable.checked_filled else R.drawable.unchecked_outline),
                        contentDescription = null,
                        tint = if (checked) colorPalette().accent else colorPalette().text,
                        modifier = Modifier
                        .padding(4.dp)
                            .size(24.dp)
                            .align(Alignment.TopStart)
                        .zIndex(2f)
                    )
                }
            } else if (sortBy() == ArtistSortBy.PlayCount) {
                val playCount = playCount()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(artistThumbnailShape())
                        .background(colorPalette().overlay)
                ) {
                    BasicText(
                        text = playCount.toString(),
                        style = typography.s.semiBold.center.color(colorPalette().onOverlay),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.Center).basicMarquee(iterations = Int.MAX_VALUE)
                    )
                }
            } else if (sortBy() == ArtistSortBy.ListeningTime) {
                val playTime = playTimeMs()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(artistThumbnailShape())
                        .background(colorPalette().overlay)
                ) {
                    BasicText(
                        text = formatAsTime(playTime),
                        style = typography.s.semiBold.center.color(colorPalette().onOverlay),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.Center).basicMarquee(iterations = Int.MAX_VALUE)
                    )
                }
            }
        }
    )
}

@Composable
internal fun BoxScope.HomeArtistReorderHandle(
    isDraggingItem: Boolean,
    dragHandle: @Composable (Modifier) -> Modifier,
) {
    Box(
        modifier = dragHandle(
            Modifier
                .padding(4.dp)
                .size(32.dp)
                .align(Alignment.TopEnd)
                .zIndex(2f)
        ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.reorder),
            contentDescription = null,
            tint = if (isDraggingItem) colorPalette().accent else colorPalette().textDisabled
        )
    }
}
