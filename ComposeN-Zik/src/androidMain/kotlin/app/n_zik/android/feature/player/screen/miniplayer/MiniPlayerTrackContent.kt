package app.n_zik.android.feature.player.screen.miniplayer

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.player.components.information.PlayerTitleBadges
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.playback.utils.isSmartShuffleRecommendation
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.items.NowPlayingSongIndicator
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.helpers.ui.conditional
import app.n_zik.android.feature.player.components.controls.getDislikedIcon
import app.n_zik.android.feature.player.components.controls.getLikedIcon
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.design.helpers.ui.semiBold

@Composable
internal fun RowScope.MiniPlayerTrackContent(
    mediaItem: MediaItem,
    player: Player,
    artworkUrl: String?,
    displayTitle: String,
    displayArtist: String,
    showArtwork: () -> Boolean,
    showSongInfo: () -> Boolean,
    artworkDrawn: () -> Boolean,
    onArtworkDrawn: () -> Unit,
    likeState: () -> Boolean?,
    disableScrollingText: () -> Boolean,
    foldProgress: () -> Float,
    contentHeight: () -> Dp,
    artworkPadding: PaddingValues,
) {
    if (showArtwork()) Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.miniFoldSize(height = contentHeight)
            .padding(artworkPadding)
    ) {
        val isCustomImage = artworkUrl?.let {
            it.startsWith("file://") || it.contains("app_covers") || it.startsWith("modified:")
        } == true

        Box(
            modifier = Modifier.miniFoldSize(width = { 48.dp - 12.dp * foldProgress() }, square = true)
        ) {
            key(artworkUrl) {
                ImageCacheFactory.Thumbnail(
                    shape = thumbnailShape(),
                    thumbnailUrl = artworkUrl,
                    onArtworkDrawn = onArtworkDrawn,
                    contentScale = if (isCustomImage) ContentScale.Crop else ContentScale.FillHeight,
                    modifier = Modifier.clip(thumbnailShape()).fillMaxSize(),
                )
            }

            // Preserve the original animation geometry, then scale its dots and gaps
            // together with the artwork instead of squeezing a fixed-width row.
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                Box(Modifier.requiredSize(48.dp).graphicsLayer {
                    val scale = 1f - .25f * foldProgress()
                    scaleX = scale
                    scaleY = scale
                }) {
                    NowPlayingSongIndicator(mediaItem.mediaId, player, containerSize = 48.dp)
                }
            }

            if (likeState() != null)
                HeaderIconButton(
                    onClick = {},
                    icon = if (likeState() == true) getLikedIcon() else getDislikedIcon(),
                    color = if (likeState() == false) colorPalette().red else colorPalette().favoritesIcon,
                    iconSize = 10.dp,
                    placementModifier = Modifier.align( Alignment.BottomStart )
                                       .absoluteOffset( x = (-5).dp )
                )
        }
    }


    if (showSongInfo()) Column(
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .miniFoldSize(height = contentHeight)
            .weight(1f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerTitleBadges(
                mediaItem.isSmartShuffleRecommendation, mediaItem.isExplicit,
                14.dp, passiveExplicit = true,
                artworkTransitionRunning = showArtwork() && !artworkDrawn(),
            )
            BasicText(
                text = displayTitle,
                style = typography().xxs.semiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .conditional(!disableScrollingText()) { basicMarquee(iterations = Int.MAX_VALUE) }
            )
        }

        BasicText(
            text = displayArtist,
            style = typography().xxs.semiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .conditional(!disableScrollingText()) { basicMarquee(iterations = Int.MAX_VALUE) }
        )
    }
}
