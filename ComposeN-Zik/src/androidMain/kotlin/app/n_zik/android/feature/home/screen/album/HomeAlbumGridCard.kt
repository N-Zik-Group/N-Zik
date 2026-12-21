@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.home.screen.album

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
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.models.Album
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.core.formatting.formatAsTime
import app.n_zik.android.design.helpers.ui.semiBold

@Composable
internal fun BoxScope.HomeAlbumGridCard(
    album: Album,
    thumbnailSizeDp: Dp,
    thumbnailSizePx: Int,
    gridReady: Boolean,
    itemSelector: ItemSelector<Album>,
    disableScrollingText: () -> Boolean,
    sortBy: () -> AlbumSortBy,
    playCount: () -> Int,
    playTimeMs: () -> Long,
    typography: Typography,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    AlbumItem(
        alternative = true,
        showAuthors = true,
        album = album,
        thumbnailSizeDp = thumbnailSizeDp,
        thumbnailSizePx = thumbnailSizePx,
        bookmarkState = when {
            album.dislikedAt != null -> false
            album.bookmarkedAt != null -> true
            else -> null
        },
        observeBookmarkState = false,
        modifier = Modifier
            .clip(uiRoundnessShape()).combinedClickable(
                enabled = gridReady,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .clip(thumbnailShape()),
        disableScrollingText = disableScrollingText(),
        isYoutubeAlbum = album.isYoutubeAlbum,
        thumbnailOverlay = {
            if( itemSelector.isActive ) {
                key(itemSelector.size) {
                    val checked = itemSelector.isSelected(album, Album::id)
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
            } else if (sortBy() == AlbumSortBy.PlayCount) {
                val playCount = playCount()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(thumbnailShape())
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
            } else if (sortBy() == AlbumSortBy.ListeningTime) {
                val playTime = playTimeMs()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(thumbnailShape())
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
