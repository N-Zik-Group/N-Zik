package app.n_zik.android.feature.player.screen.artwork

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.design.glass.overlay.hasOverlayContent
import app.n_zik.android.design.glass.overlay.rememberOverlayTransition
import app.n_zik.android.feature.player.components.artwork.PlayerCarouselCover
import app.n_zik.android.feature.player.components.artwork.PlayerCoverIdentity
import app.n_zik.android.feature.player.components.artwork.ReportPresentedPlayerCover
import app.n_zik.android.feature.player.components.artwork.rememberPlayerCoverIdentity
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.painter.imageLoadingViewport
import app.n_zik.android.core.coil.painter.rememberImageLoadingViewportPainter
import app.n_zik.android.design.theme.options.ThumbnailCoverType
import app.n_zik.android.design.items.NowPlayingSongIndicator
import app.n_zik.android.feature.player.components.artwork.RotateThumbnailCoverAnimationModern
import app.n_zik.android.feature.player.screen.stats.StatsCoverAvailability
import app.n_zik.android.feature.player.screen.stats.StatsForNerds
import app.n_zik.android.feature.player.screen.stats.isReadyForStats
import app.n_zik.android.design.styling.Dimensions

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun PlayerCarouselArtwork(
    coverPainter: Painter,
    player: Player,
    pageItem: MediaItem?,
    pagerState: PagerState,
    pageIndex: Int,
    showCoverThumbnailAnimation: Boolean,
    imageCoverSize: Float,
    decorationsActive: Boolean,
    coverThumbnailAnimation: ThumbnailCoverType,
    showDragIndicator: () -> Boolean,
) {
    if (showCoverThumbnailAnimation)
        RotateThumbnailCoverAnimationModern(
            painter = coverPainter,
            isSongPlaying = player.isPlaying,
            modifier = Modifier.fillMaxSize(),
            state = pagerState,
            it = pageIndex,
            imageCoverSize = imageCoverSize,
            rotationActive = decorationsActive,
            type = coverThumbnailAnimation
        )
    else {
        val viewportPainter = rememberImageLoadingViewportPainter(coverPainter)
        Image(
            painter = viewportPainter,
            contentDescription = "",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().imageLoadingViewport(viewportPainter)
        )
        if (showDragIndicator() && pageIndex == player.currentMediaItemIndex) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                NowPlayingSongIndicator(
                    pageItem?.mediaId.orEmpty(), player,
                    Dimensions.thumbnails.album
                )
            }
        }
    }
}

internal fun matchesPlayerCarouselStatsCover(
    pageIndex: Int,
    playingIndex: Int,
    centeredPage: Int,
    pageCover: PlayerCoverIdentity,
    playingCover: PlayerCoverIdentity,
): Boolean = pageIndex == playingIndex && pageIndex == centeredPage && pageCover == playingCover

@UnstableApi
@Composable
@NonSkippableComposable
internal fun PlayerCarouselPage(
    pageIndex: Int,
    pageItem: MediaItem?,
    player: Player,
    pagerState: PagerState,
    playingMediaId: String,
    coverUrl: (MediaItem?) -> String?,
    publishArtworkColors: () -> Boolean,
    onArtworkDrawn: (MutableState<Boolean>) -> Unit,
    isActiveCoverPage: (PlayerCoverIdentity) -> Boolean,
    coverOccurrence: Long,
    onCoverSettled: (Long, PlayerCoverIdentity) -> Unit,
    playingCover: PlayerCoverIdentity,
    statsCoverAvailability: StatsCoverAvailability?,
    isShowingStatsForNerds: () -> Boolean,
    onDismissStats: () -> Unit,
    isShowingLyrics: Boolean,
    lyricsOnCover: Boolean,
    isShowingVisualizer: Boolean,
    visualizerOnCover: Boolean,
    onDismissLyrics: () -> Unit,
    durationProvider: () -> Long,
    clickLyricsText: Boolean,
    isLandscape: Boolean,
    coverModifier: () -> (@Composable (Boolean) -> Modifier),
    showCoverThumbnailAnimation: Boolean,
    imageCoverSize: Float,
    decorationsActive: Boolean,
    coverThumbnailAnimation: ThumbnailCoverType,
    showDragIndicator: () -> Boolean,
) {
    val pageCover = rememberPlayerCoverIdentity(pageItem?.mediaId.orEmpty(), coverUrl(pageItem).orEmpty())
    val artworkDrawn = remember(pageCover) { mutableStateOf(false) }
    val coverPainter = ImageCacheFactory.Painter(
        thumbnailUrl = pageCover.artworkUri,
        publishArtworkColors = publishArtworkColors(),
        onArtworkDrawn = { onArtworkDrawn(artworkDrawn) },
        playerArtworkMediaId = pageItem?.mediaId,
    )
    ReportPresentedPlayerCover(
        identity = pageCover,
        ready = artworkDrawn.value,
        active = isActiveCoverPage(pageCover),
        motionSettled = pageIndex == pagerState.settledPage && !pagerState.isScrollInProgress,
        occurrence = coverOccurrence,
    ) { onCoverSettled(coverOccurrence, pageCover) }

    val playingIndex = player.currentMediaItemIndex
    val hasPlaybackError = player.playerError != null
    val showsDiscOnly = showCoverThumbnailAnimation && (
        coverThumbnailAnimation == ThumbnailCoverType.CD ||
            coverThumbnailAnimation == ThumbnailCoverType.Vinyl && imageCoverSize <= 0f
        )
    val statsTransition = if (statsCoverAvailability != null && pageItem != null &&
        matchesPlayerCarouselStatsCover(pageIndex, playingIndex, pagerState.currentPage, pageCover, playingCover) &&
        pageCover.isReadyForStats(artworkDrawn.value, showsDiscOnly)
    ) {
        key(pageCover) {
            if (!hasPlaybackError) statsCoverAvailability.ReportAvailable()
            rememberOverlayTransition(!hasPlaybackError && isShowingStatsForNerds())
        }
    } else null

    PlayerCarouselCover(
        page = pageIndex,
        playingIndex = playingIndex,
        mediaItem = pageItem,
        playingMediaId = playingMediaId,
        showingLyrics = isShowingLyrics,
        lyricsOnCover = lyricsOnCover,
        showingVisualizer = isShowingVisualizer,
        visualizerOnCover = visualizerOnCover,
        hasPlaybackError = hasPlaybackError,
        onDismissLyrics = onDismissLyrics,
        durationProvider = durationProvider,
        clickLyricsText = clickLyricsText,
        isLandscape = isLandscape,
        coverModifier = coverModifier(),
        stats = if (statsTransition != null && statsTransition.hasOverlayContent) {
            {
                key(pageCover) {
                    StatsForNerds(
                        mediaId = pageCover.mediaId,
                        isDisplayed = statsTransition.targetState,
                        onDismiss = onDismissStats,
                        modifier = if (showCoverThumbnailAnimation) Modifier.clip(CircleShape) else Modifier,
                        transitionState = statsTransition,
                    )
                }
            }
        } else null,
    ) {
        PlayerCarouselArtwork(
            coverPainter = coverPainter,
            player = player,
            pageItem = pageItem,
            pagerState = pagerState,
            pageIndex = pageIndex,
            showCoverThumbnailAnimation = showCoverThumbnailAnimation,
            imageCoverSize = imageCoverSize,
            decorationsActive = decorationsActive,
            coverThumbnailAnimation = coverThumbnailAnimation,
            showDragIndicator = showDragIndicator,
        )
    }
}
