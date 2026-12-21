package app.n_zik.android.feature.player.screen.scene

import android.content.Context
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch

import app.n_zik.android.feature.player.components.artwork.PlayerCoverIdentity
import app.n_zik.android.feature.player.components.artwork.playerCoverArtworkVisible
import app.n_zik.android.feature.player.components.layout.PlayerPortraitThumbnailFrame
import app.n_zik.android.feature.player.components.layout.playerThumbnailPadding
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.screen.artwork.Thumbnail
import app.n_zik.android.feature.player.screen.artwork.thumbnailpause
import app.n_zik.android.feature.player.screen.stats.StatsCoverAvailability
import app.n_zik.android.core.coroutines.NzikDispatchers

@ExperimentalAnimationApi
@UnstableApi
@Composable
internal fun PlayerPortraitThumbnail(
    context: Context,
    player: Player,
    mediaItem: MediaItem,
    coverUrl: (MediaItem?) -> String?,
    isLandscape: Boolean,
    showthumbnail: Boolean,
    thumbnailType: ThumbnailType,
    thumbnailSizeDp: Float,
    thumbnailSizeLDp: Float,
    playerType: PlayerType,
    isShowingLyrics: Boolean,
    lyricsOnCover: Boolean,
    onShowLyrics: (Boolean) -> Unit,
    isShowingVisualizer: Boolean,
    visualizerOnCover: Boolean,
    onShowVisualizer: (Boolean) -> Unit,
    visiblePlayerArtwork: Boolean,
    thumbnailOwnsArtwork: Boolean,
    fullscreenPagerOwnsArtwork: Boolean,
    prefetchAdjacentArtwork: Boolean,
    prefetchAfterTransition: Boolean,
    thumbnailTransition: MutableState<Transition<Timeline.Window>?>,
    decorationsActive: Boolean,
    expectsForegroundCover: Boolean,
    coverOccurrence: Long,
    onCoverSettled: (Long, PlayerCoverIdentity) -> Unit,
    thumbnailTapEnabled: Boolean,
    isShowingStatsForNerds: () -> Boolean,
    statsCoverAvailability: StatsCoverAvailability?,
    onShowStatsForNerds: (Boolean) -> Unit,
    onDoubleTapRotation: () -> Unit,
    swipeEnabled: () -> Boolean,
    threshold: () -> Float,
    shouldBePlaying: Boolean,
) {
    val deltaX = remember { mutableStateOf(0f) }

    PlayerPortraitThumbnailFrame(
        enabled = !isLandscape && playerCoverArtworkVisible(showthumbnail, isShowingLyrics,
            lyricsOnCover, isShowingVisualizer, visualizerOnCover),
        verticalPadding = if (thumbnailType == ThumbnailType.Modern) 16.dp else 0.dp,
        contentPadding = playerThumbnailPadding(thumbnailSizeDp),
    ) {
        Thumbnail(
            currentArtworkUrl = coverUrl(mediaItem),
            publishArtworkColors = visiblePlayerArtwork && thumbnailOwnsArtwork && !fullscreenPagerOwnsArtwork,
            prefetchAdjacentArtwork = prefetchAdjacentArtwork,
            prefetchAfterTransition = prefetchAfterTransition,
            onWindowTransition = remember(thumbnailTransition) { { thumbnailTransition.value = it } },
            rotationActive = decorationsActive,
            onArtworkPresented = if (expectsForegroundCover && thumbnailOwnsArtwork) {
                { identity -> onCoverSettled(coverOccurrence, identity) }
            } else null,
            presentationOccurrence = coverOccurrence,
            thumbnailTapEnabledKey = thumbnailTapEnabled,
            isShowingLyrics = isShowingLyrics,
            onShowLyrics = onShowLyrics,
            isShowingStatsForNerds = isShowingStatsForNerds,
            statsCoverAvailability = statsCoverAvailability,
            onShowStatsForNerds = onShowStatsForNerds,
            isShowingVisualizer = isShowingVisualizer,
            onShowEqualizer = onShowVisualizer,
            showthumbnail = showthumbnail,
            verticalPadding = if (isLandscape) 0.dp else 8.dp,
            onMaximize = {},
            onDoubleTap = {
                val currentMediaItem = player.currentMediaItem
                currentMediaItem
                    ?.takeIf { it.mediaId == mediaItem.mediaId }
                    ?.let { item ->
                        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                            YouTubeSync.rotateSongLikeState(context, item)
                        }
                    }
                onDoubleTapRotation()
            },
            modifier = Modifier
                .playerTrackSwipe(
                    player = player,
                    dragOffset = deltaX,
                    swipeEnabled = swipeEnabled,
                    threshold = threshold,
                )
                .padding(all = playerThumbnailPadding(if (isLandscape) thumbnailSizeLDp else thumbnailSizeDp, isLandscape))
                .then(
                    if (playerType == PlayerType.Essential) Modifier.thumbnailpause(shouldBePlaying)
                    else Modifier
                ),
        )
    }
}
