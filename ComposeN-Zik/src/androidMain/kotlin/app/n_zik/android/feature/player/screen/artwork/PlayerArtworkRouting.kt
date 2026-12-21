package app.n_zik.android.feature.player.screen.artwork

import android.view.Window
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch

import app.n_zik.android.appRunningInBackground
import app.n_zik.android.design.glass.artwork.rememberGlassArtwork
import app.n_zik.android.feature.player.components.artwork.CarouselButtonNavigation
import app.n_zik.android.feature.player.components.artwork.PlayerCoverOverlayPolicy
import app.n_zik.android.feature.player.components.artwork.playerCoverArtworkVisible
import app.n_zik.android.feature.player.components.artwork.playerCoverOverlayPolicy
import app.n_zik.android.feature.player.components.layout.playerLandscapeArtworkColumnVisible
import app.n_zik.android.feature.player.components.artwork.shouldWaitForPlayerBackdrop
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.design.theme.options.ThumbnailCoverType
import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.playback.utils.playPreviousIfAvailable
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState
import app.n_zik.android.feature.player.screen.scene.PlayerArtworkPreferences
import app.n_zik.android.feature.player.screen.scene.PlayerSceneEnvironment
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.playback.controls.mediaItems

internal class PlayerArtworkRouting(
    val showLandscapeArtworkColumn: Boolean,
    val coverOverlayPolicy: PlayerCoverOverlayPolicy,
    val coverArtworkVisible: Boolean,
    val fullCoverPresentation: Boolean,
    val showFullScreenArtworkPager: Boolean,
    val artworkPreviewPage: Int?,
    val visiblePlayerArtwork: Boolean,
    val fullscreenPagerOwnsArtwork: Boolean,
    val carouselOwnsArtwork: Boolean,
    val expandedArtworkStack: Boolean,
    val carouselButtons: CarouselButtonNavigation,
    val carouselPagerMountedState: MutableState<Boolean>,
    val carouselArtworkRevisionState: State<Int>,
    val onArtworkDrawn: (MutableState<Boolean>) -> Unit,
    val thumbnailOwnsArtwork: Boolean,
    val hasForegroundArtwork: Boolean,
    val expectsForegroundCover: Boolean,
    val colorArtworkItem: MediaItem,
    val previewCarouselNavigation: (Boolean) -> Boolean,
    val coverUrl: (MediaItem?) -> String?,
)

@UnstableApi
@Composable
internal fun rememberPlayerArtworkRouting(
    player: Player,
    mediaItem: MediaItem,
    mediaItems: List<MediaItem>,
    pagerState: PagerState,
    pagerStateFS: PagerState,
    artworkPreferences: PlayerArtworkPreferences,
    overlays: PlayerOverlayState,
    isLandscape: Boolean,
    expandedplayer: Boolean,
    playerContentVisible: Boolean,
    showInlineVideo: Boolean,
): PlayerArtworkRouting {
    val showvisthumbnail by artworkPreferences.showvisthumbnailState
    var imageCoverSize by artworkPreferences.imageCoverSizeState
    var showthumbnail by artworkPreferences.showthumbnailState
    val playerType by artworkPreferences.playerTypeState
    val playerBackgroundColors by artworkPreferences.playerBackgroundColorsState
    val showCoverThumbnailAnimation by artworkPreferences.showCoverThumbnailAnimationState
    val coverThumbnailAnimation by artworkPreferences.coverThumbnailAnimationState
    val albumCoverRotation by artworkPreferences.albumCoverRotationState
    val carousel by artworkPreferences.carouselState
    val thumbnailType by artworkPreferences.thumbnailTypeState
    val lyricsShownOnCover = artworkPreferences.lyricsShownOnCover
    var isShowingLyrics by overlays.showLyrics
    var isShowingVisualizer by overlays.showVisualizer

    val showLandscapeArtworkColumn = showInlineVideo || !isLandscape ||
        playerLandscapeArtworkColumnVisible(playerType, thumbnailType, expandedplayer, showthumbnail)
    val coverOverlayPolicy = playerCoverOverlayPolicy(
        lyricsOnCover = lyricsShownOnCover && showLandscapeArtworkColumn,
        visualizerOnCover = showvisthumbnail && showthumbnail && showLandscapeArtworkColumn,
    )
    val coverArtworkVisible = playerCoverArtworkVisible(
        showthumbnail, isShowingLyrics, coverOverlayPolicy.lyricsOnCover,
        isShowingVisualizer, coverOverlayPolicy.visualizerOnCover,
    )
    val fullCoverPresentation = !playerLandscapeArtworkColumnVisible(playerType, thumbnailType, expandedplayer, showthumbnail)
    val showFullScreenArtworkPager = playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor &&
        playerType == PlayerType.Modern && (!showthumbnail || albumCoverRotation)
    val artworkPreviewPage = when {
        showFullScreenArtworkPager -> pagerStateFS.currentPage
        playerType == PlayerType.Modern && showLandscapeArtworkColumn && coverArtworkVisible -> pagerState.currentPage
        else -> null
    }
    val currentSwipedMediaItem = artworkPreviewPage
        ?.takeIf { !fullCoverPresentation }
        ?.let(mediaItems::getOrNull) ?: mediaItem
    val playingArtwork = rememberGlassArtwork(player)
    fun coverUrl(item: MediaItem?): String? =
        playingArtwork?.takeIf { it.mediaId == item?.mediaId }?.uri ?: item?.mediaMetadata?.artworkUri?.toString()
    val visiblePlayerArtwork = playerContentVisible && !appRunningInBackground
    val fullscreenPagerOwnsArtwork = showFullScreenArtworkPager && !fullCoverPresentation
    val carouselOwnsArtwork = !showInlineVideo && playerType == PlayerType.Modern &&
        showLandscapeArtworkColumn && coverArtworkVisible &&
        (!isLandscape || !fullCoverPresentation) && !fullscreenPagerOwnsArtwork
    val expandedArtworkStack = carouselOwnsArtwork && carousel && expandedplayer
    val carouselButtonScope = rememberCoroutineScope()
    val carouselButtons = remember(player, pagerState) { CarouselButtonNavigation(player, pagerState, carouselButtonScope) }
    val carouselPagerMountedState = remember(pagerState) { mutableStateOf(false) }
    val carouselPagerMounted by carouselPagerMountedState
    val carouselButtonMotion by rememberUpdatedState(
        carouselOwnsArtwork && visiblePlayerArtwork && !isShowingLyrics,
    )
    val deferMinimalButtonSkip by rememberUpdatedState(
        playerType == PlayerType.Essential && visiblePlayerArtwork && !showInlineVideo,
    )
    val previewCarouselNavigation: (Boolean) -> Boolean = remember(carouselButtons, player) {
        { forward ->
            when {
                carouselButtons.move(forward) {
                    carouselButtonMotion && carouselPagerMounted && pagerState.layoutInfo.visiblePagesInfo.isNotEmpty()
                } -> true
                deferMinimalButtonSkip -> {
                    // Let the click feedback start before dispatching Media3's track callbacks.
                    carouselButtonScope.launch {
                        withFrameNanos { }
                        if (forward) player.playNextIfAvailable() else player.playPreviousIfAvailable()
                    }
                    true
                }
                else -> false
            }
        }
    }
    DisposableEffect(carouselButtons) { onDispose { carouselButtons.cancel() } }
    val carouselArtworkRevisionState = remember(expandedArtworkStack) { mutableIntStateOf(0) }
    var carouselArtworkRevision by carouselArtworkRevisionState
    fun reportCarouselArtworkDrawn(drawn: MutableState<Boolean>) {
        if (drawn.value) return
        drawn.value = true
        // A newly visible neighbor can change the pixels behind already measured controls.
        if (expandedArtworkStack) carouselArtworkRevision++
    }
    val thumbnailOwnsArtwork = !showInlineVideo && playerType == PlayerType.Essential &&
        showLandscapeArtworkColumn && coverArtworkVisible
    val drawsArtwork = !showCoverThumbnailAnimation || (
        coverThumbnailAnimation != ThumbnailCoverType.CD &&
            (coverThumbnailAnimation != ThumbnailCoverType.Vinyl || !carouselOwnsArtwork || imageCoverSize > 0f)
        )
    val hasForegroundArtwork =
        fullscreenPagerOwnsArtwork || (drawsArtwork && (carouselOwnsArtwork || thumbnailOwnsArtwork))
    val expectsForegroundCover = visiblePlayerArtwork && hasForegroundArtwork
    val colorArtworkItem = if (fullscreenPagerOwnsArtwork) currentSwipedMediaItem else mediaItem

    return PlayerArtworkRouting(
        showLandscapeArtworkColumn,
        coverOverlayPolicy,
        coverArtworkVisible,
        fullCoverPresentation,
        showFullScreenArtworkPager,
        artworkPreviewPage,
        visiblePlayerArtwork,
        fullscreenPagerOwnsArtwork,
        carouselOwnsArtwork,
        expandedArtworkStack,
        carouselButtons,
        carouselPagerMountedState,
        carouselArtworkRevisionState,
        ::reportCarouselArtworkDrawn,
        thumbnailOwnsArtwork,
        hasForegroundArtwork,
        expectsForegroundCover,
        colorArtworkItem,
        previewCarouselNavigation,
        ::coverUrl,
    )
}

internal class PlayerArtworkTransition(
    val backgroundArtworkPager: PagerState?,
    val thumbnailTransition: MutableState<Transition<Timeline.Window>?>,
    val artworkTransitionRunning: Boolean,
    val settledArtworkMatches: Boolean,
)

@UnstableApi
@Composable
internal fun rememberPlayerArtworkTransition(
    player: Player,
    mediaItem: MediaItem,
    pagerState: PagerState,
    pagerStateFS: PagerState,
    routing: PlayerArtworkRouting,
    preparedArtwork: PreparedPlayerArtwork,
    scene: PlayerSceneEnvironment,
    artworkInMotion: MutableState<Boolean>?,
): PlayerArtworkTransition {
    val fullCoverPresentation = routing.fullCoverPresentation
    val showFullScreenArtworkPager = routing.showFullScreenArtworkPager
    val visiblePlayerArtwork = routing.visiblePlayerArtwork
    val carouselOwnsArtwork = routing.carouselOwnsArtwork
    val thumbnailOwnsArtwork = routing.thumbnailOwnsArtwork
    val expectsForegroundCover = routing.expectsForegroundCover
    val holdBackgroundArtwork = preparedArtwork.holdBackgroundArtwork
    val backgroundArtwork = preparedArtwork.backgroundArtwork
    val waitForBlurredCover = scene.waitForBlurredCover
    var settledBackdrop by scene.settledBackdropState

    val backgroundArtworkPager = when {
        showFullScreenArtworkPager -> pagerStateFS
        carouselOwnsArtwork -> pagerState
        else -> null
    }
    val thumbnailTransition = remember(player) { mutableStateOf<Transition<Timeline.Window>?>(null) }
    val artworkTransitionRunning = visiblePlayerArtwork && when {
        backgroundArtworkPager != null -> backgroundArtworkPager.isScrollInProgress ||
            (backgroundArtworkPager.layoutInfo.visiblePagesInfo.isNotEmpty() &&
                player.currentMediaItemIndex in 0 until backgroundArtworkPager.pageCount &&
                backgroundArtworkPager.settledPage != player.currentMediaItemIndex)
        thumbnailOwnsArtwork -> thumbnailTransition.value?.let { transition ->
            transition.isRunning || transition.currentState.uid != transition.targetState.uid ||
                transition.targetState.mediaItem.mediaId != mediaItem.mediaId
        } == true
        else -> false
    }
    val settledArtworkMatches = settledBackdrop?.identity?.let { identity ->
        identity.artworkUri == backgroundArtwork.coverUrl.orEmpty() && identity.sourceRevision == backgroundArtwork.coverRevision
    } == true
    if (artworkInMotion != null) {
        val waitingForBackdrop = shouldWaitForPlayerBackdrop(
            blurredBackground = waitForBlurredCover,
            expectsForegroundCover = expectsForegroundCover,
            fullscreenPagerOwnsPresentation = showFullScreenArtworkPager && fullCoverPresentation,
            artworkUri = backgroundArtwork.coverUrl,
            backdropMatches = settledArtworkMatches,
        )
        val artworkMoving = visiblePlayerArtwork && (holdBackgroundArtwork || waitingForBackdrop || (backgroundArtworkPager != null &&
            (backgroundArtworkPager.isScrollInProgress || backgroundArtworkPager.settledPage != player.currentMediaItemIndex)))
        SideEffect { artworkInMotion.value = artworkMoving }
        DisposableEffect(artworkInMotion) { onDispose { artworkInMotion.value = false } }
    }

    return PlayerArtworkTransition(backgroundArtworkPager, thumbnailTransition, artworkTransitionRunning, settledArtworkMatches)
}
