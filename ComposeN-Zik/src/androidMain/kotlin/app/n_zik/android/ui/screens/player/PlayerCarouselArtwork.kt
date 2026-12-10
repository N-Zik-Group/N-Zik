package app.n_zik.android.ui.screens.player

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.n_zik.android.components.player.PlayerCarouselCover
import app.n_zik.android.components.player.PlayerCoverIdentity
import app.n_zik.android.components.player.ReportFirstPresentedPlayerCover
import app.n_zik.android.components.player.ReportPresentedPlayerCover
import app.n_zik.android.components.player.rememberPlayerCoverIdentity
import app.n_zik.android.core.coil.ImageCacheFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.core.coil.imageLoadingViewport
import app.n_zik.android.core.coil.rememberImageLoadingViewportPainter
import app.n_zik.android.enums.ThumbnailCoverType
import app.n_zik.android.ui.components.themed.NowPlayingSongIndicator
import app.n_zik.android.ui.components.themed.RotateThumbnailCoverAnimationModern
import app.n_zik.android.ui.styling.Dimensions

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

@Composable
internal fun rememberPlayerCarouselPageCover(
    pageItem: MediaItem?,
    coverUrl: (MediaItem?) -> String?,
    publishArtworkColors: () -> Boolean,
    onArtworkDrawn: (MutableState<Boolean>) -> Unit,
    isActiveCoverPage: (PlayerCoverIdentity) -> Boolean,
    isMotionSettled: () -> Boolean,
    coverOccurrence: Long,
    canReportFirstCover: Boolean,
    onCoverSettled: (Long, PlayerCoverIdentity) -> Unit,
    onFirstCoverPresented: (Long, PlayerCoverIdentity) -> Unit,
): Painter {
    val pageCover = rememberPlayerCoverIdentity(pageItem?.mediaId.orEmpty(), coverUrl(pageItem).orEmpty())
    val artworkDrawn = remember(pageCover) { mutableStateOf(false) }
    val coverPainter = ImageCacheFactory.Painter(
        thumbnailUrl = pageCover.artworkUri,
        publishArtworkColors = publishArtworkColors(),
        onArtworkDrawn = { onArtworkDrawn(artworkDrawn) },
        playerArtworkMediaId = pageItem?.mediaId,
    )
    val activeCoverPage = isActiveCoverPage(pageCover)
    ReportPresentedPlayerCover(
        identity = pageCover,
        ready = artworkDrawn.value,
        active = activeCoverPage,
        motionSettled = isMotionSettled(),
        occurrence = coverOccurrence,
    ) { onCoverSettled(coverOccurrence, pageCover) }
    if (canReportFirstCover) {
        ReportFirstPresentedPlayerCover(
            occurrence = coverOccurrence,
            identity = pageCover,
            ready = artworkDrawn.value,
            active = activeCoverPage,
            onPresented = onFirstCoverPresented,
        )
    }
    return coverPainter
}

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
    canReportFirstCover: Boolean,
    onCoverSettled: (Long, PlayerCoverIdentity) -> Unit,
    onFirstCoverPresented: (Long, PlayerCoverIdentity) -> Unit,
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
    val coverPainter = rememberPlayerCarouselPageCover(
        pageItem = pageItem,
        coverUrl = coverUrl,
        publishArtworkColors = publishArtworkColors,
        onArtworkDrawn = onArtworkDrawn,
        isActiveCoverPage = isActiveCoverPage,
        isMotionSettled = { pageIndex == pagerState.settledPage && !pagerState.isScrollInProgress },
        coverOccurrence = coverOccurrence,
        canReportFirstCover = canReportFirstCover,
        onCoverSettled = onCoverSettled,
        onFirstCoverPresented = onFirstCoverPresented,
    )

    PlayerCarouselCover(
        page = pageIndex,
        playingIndex = player.currentMediaItemIndex,
        mediaItem = pageItem,
        playingMediaId = playingMediaId,
        showingLyrics = isShowingLyrics,
        lyricsOnCover = lyricsOnCover,
        showingVisualizer = isShowingVisualizer,
        visualizerOnCover = visualizerOnCover,
        hasPlaybackError = player.playerError != null,
        onDismissLyrics = onDismissLyrics,
        durationProvider = durationProvider,
        clickLyricsText = clickLyricsText,
        isLandscape = isLandscape,
        coverModifier = coverModifier(),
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
