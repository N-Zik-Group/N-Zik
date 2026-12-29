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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.delay

import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.data.settings.miniPlayerQualityKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.icons.getDislikedIcon
import app.n_zik.android.design.icons.getLikedIcon
import app.n_zik.android.design.items.NowPlayingSongIndicator
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.player.components.information.LocalPlayerTitleArtworkTransitionRunning
import app.n_zik.android.feature.player.components.information.PlayerTitleBadges
import app.n_zik.android.feature.player.components.information.rememberPlayerTitleBadgeTransition
import app.n_zik.android.feature.player.screen.stats.PlaybackQualitySlot
import app.n_zik.android.feature.player.screen.stats.playbackQualityText
import app.n_zik.android.playback.utils.isSmartShuffleRecommendation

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
    if (showArtwork()) MiniTrackArtwork(
        mediaItem, player, artworkUrl, onArtworkDrawn, likeState, foldProgress, contentHeight, artworkPadding,
    )
    val badgeSize = 18.dp
    if (showSongInfo()) Column(
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .miniFoldSize(height = contentHeight)
            .weight(1f)
    ) {
        val qualityVisible by remember(foldProgress) { derivedStateOf { foldProgress() < 1f } }
        val showQuality by rememberPreference(miniPlayerQualityKey, true)
        val showLine = qualityVisible && showQuality
        val quality = if (showLine) playbackQualityText(mediaItem.mediaId, miniPlayerQualityKey) else null
        val waitingForCover = rememberMiniBadgeHold(
            mediaItem.mediaId, showArtwork() && !artworkDrawn(), showLine && quality == null,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerTitleBadges(
                rememberPlayerTitleBadgeTransition(
                    mediaItem.isSmartShuffleRecommendation, mediaItem.isExplicit, waitingForCover,
                ),
                badgeSize, gap = 5.dp, passiveExplicit = true,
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
        if (showLine) {
            CompositionLocalProvider(LocalPlayerTitleArtworkTransitionRunning provides waitingForCover) {
                PlaybackQualitySlot(
                    quality,
                    Modifier.clipToBounds().layout { measurable, constraints ->
                        val child = measurable.measure(constraints)
                        val visible = (1f - foldProgress()).coerceIn(0f, 1f)
                        layout(child.width, (child.height * visible).toInt()) {
                            child.placeRelativeWithLayer(0, 0) { alpha = visible }
                        }
                    },
                    alignment = Alignment.CenterStart,
                    badgeSize = badgeSize,
                )
            }
        }
    }
}

@Composable
private fun MiniTrackArtwork(
    mediaItem: MediaItem,
    player: Player,
    artworkUrl: String?,
    onArtworkDrawn: () -> Unit,
    likeState: () -> Boolean?,
    foldProgress: () -> Float,
    contentHeight: () -> Dp,
    artworkPadding: PaddingValues,
) {
    Box(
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
                    fallbackIfAbsent = true,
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
}

/** Let a skip finish its first layout before starting the same badge transitions as the player. */
@Composable
internal fun rememberMiniBadgeHold(id: String, artworkPending: Boolean, qualityPending: Boolean): Boolean {
    val presented = remember { mutableStateOf(id) }
    if (presented.value == id) return false
    // A cached cover can be ready before the stream. Bound the wait by track, not by each update.
    LaunchedEffect(id) {
        delay(400)
        presented.value = id
    }
    if (!artworkPending && !qualityPending) LaunchedEffect(id, Unit) {
        repeat(2) { withFrameNanos { } }
        presented.value = id
    }
    return true
}
