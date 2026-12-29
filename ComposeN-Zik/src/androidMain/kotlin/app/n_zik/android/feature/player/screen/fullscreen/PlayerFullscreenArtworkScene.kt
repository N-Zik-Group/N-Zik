package app.n_zik.android.feature.player.screen.fullscreen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.appRunningInBackground
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.theme.options.SwipeAnimationNoThumbnail
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkLayers
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkRouting
import app.n_zik.android.feature.player.screen.artwork.conditional
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState
import app.n_zik.android.feature.player.screen.scene.PlayerArtworkPreferences
import app.n_zik.android.feature.player.screen.scene.PlayerQueueObservation
import app.n_zik.android.feature.player.screen.scene.PlayerSceneBackdrop
import app.n_zik.android.feature.player.screen.scene.PlayerSceneEnvironment
import app.n_zik.android.feature.player.screen.scene.PlayerTrackState
import app.n_zik.android.playback.controls.mediaItems

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BoxScope.PlayerLandscapeFullscreenArtwork(
    player: Player,
    playerUpdateTrigger: Int,
    playerContentVisible: Boolean,
    pagerStateFS: PagerState,
    routing: PlayerArtworkRouting,
    scene: PlayerSceneEnvironment,
    backdrop: PlayerSceneBackdrop,
    artworkPreferences: PlayerArtworkPreferences,
    overlays: PlayerOverlayState,
    track: PlayerTrackState,
    queue: PlayerQueueObservation,
    layers: PlayerArtworkLayers,
    screenWidth: Dp,
    screenHeight: Dp,
    playerGradientStartYState: State<Float>,
) {
    val playerGradientStartY by playerGradientStartYState
    val fullCoverPresentation = routing.fullCoverPresentation
    val showFullScreenArtworkPager = routing.showFullScreenArtworkPager
    val visiblePlayerArtwork = routing.visiblePlayerArtwork
    val expectsForegroundCover = routing.expectsForegroundCover
    val decorationsActive = scene.decorationsActive
    val blurredVeilEnd = backdrop.blurredVeilEnd
    val blurredVeilBase = backdrop.blurredVeilBase
    var showthumbnail by artworkPreferences.showthumbnailState
    val albumCoverRotation by artworkPreferences.albumCoverRotationState
    val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
    var isShowingLyrics by overlays.showLyrics
    var isActuallyPlaying by track.isActuallyPlayingState
    val mediaItems by queue.mediaItemsState
    val fullCoverPagerPage = layers.fullCoverPagerPage
    val fullscreenBlurredCover = layers.fullscreenBlurredCover

    fun rotateFullscreenArtwork(): Boolean = albumCoverRotation && (isShowingLyrics || showthumbnail)

    if (showFullScreenArtworkPager) {
        PlayerFullscreenArtworkPager(
            pagerState = pagerStateFS,
            player = player,
            playerUpdateTrigger = playerUpdateTrigger,
            appRunningInBackground = appRunningInBackground,
            playerContentVisible = playerContentVisible,
            swipeSensitivity = playerSwipeSensitivity,
            beyondViewportPageCount = 1,
            rotateCover = ::rotateFullscreenArtwork,
            decorationsActive = decorationsActive,
            isPlaying = { isActuallyPlaying },
            fullCoverPresentation = fullCoverPresentation,
            expectsForegroundCover = expectsForegroundCover,
            visiblePlayerArtwork = visiblePlayerArtwork,
            mediaItemAt = { mediaItems.getOrNull(it) },
            coverUrl = routing.coverUrl,
            fullCoverPage = fullCoverPagerPage,
            blurredCover = fullscreenBlurredCover,
            coverModifier = { page, rotation ->
                Modifier
                    .zIndex(if (page == pagerStateFS.currentPage) 1f else 0.9f)
                    .conditional(albumCoverRotation) {
                        graphicsLayer {
                            val rotate = isShowingLyrics || showthumbnail
                            val coverScale = if (rotate) (screenWidth / screenHeight) + 0.5f else 1f
                            scaleX = coverScale
                            scaleY = coverScale
                            rotationZ = if (page == pagerStateFS.settledPage && rotate) rotation.value else 0f
                        }
                    }
                    .clip(uiRoundnessShape())
            },
        )

        PlayerFullscreenArtworkVeil(playerGradientStartY, blurredVeilEnd, blurredVeilBase)
    }
}

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BoxScope.PlayerPortraitFullscreenArtwork(
    player: Player,
    playerUpdateTrigger: Int,
    playerContentVisible: Boolean,
    pagerStateFS: PagerState,
    routing: PlayerArtworkRouting,
    scene: PlayerSceneEnvironment,
    backdrop: PlayerSceneBackdrop,
    artworkPreferences: PlayerArtworkPreferences,
    overlays: PlayerOverlayState,
    track: PlayerTrackState,
    queue: PlayerQueueObservation,
    layers: PlayerArtworkLayers,
    screenWidth: Dp,
    screenHeight: Dp,
    playerGradientStartYState: State<Float>,
    isDraggedFSState: State<Boolean>,
    circleOffsetYState: MutableState<Float>,
    expandedplayer: Boolean,
    isShowingStandaloneLyrics: Boolean,
    previewControls: @Composable (Int) -> Unit,
) {
    val playerGradientStartY by playerGradientStartYState
    val fullCoverPresentation = routing.fullCoverPresentation
    val showFullScreenArtworkPager = routing.showFullScreenArtworkPager
    val visiblePlayerArtwork = routing.visiblePlayerArtwork
    val expectsForegroundCover = routing.expectsForegroundCover
    val decorationsActive = scene.decorationsActive
    val blurredVeilEnd = backdrop.blurredVeilEnd
    val blurredVeilBase = backdrop.blurredVeilBase
    val showthumbnail by artworkPreferences.showthumbnailState
    val albumCoverRotation by artworkPreferences.albumCoverRotationState
    val swipeAnimationNoThumbnail by artworkPreferences.swipeAnimationNoThumbnailState
    val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
    val isShowingLyrics by overlays.showLyrics
    val isActuallyPlaying by track.isActuallyPlayingState
    val mediaItems by queue.mediaItemsState
    val fullCoverPagerPage = layers.fullCoverPagerPage
    val fullscreenBlurredCover = layers.fullscreenBlurredCover

    val rotateFullscreenArtwork = { artworkPreferences.rotatesFullscreen(overlays) }

    val isDraggedFS by isDraggedFSState
    var circleOffsetY by circleOffsetYState

    if (showFullScreenArtworkPager) {
         val scaleAnimationFloat by animateFloatAsState(
             if (isDraggedFS) 0.85f else 1f, label = ""
         )
         PlayerFullscreenArtworkPager(
             pagerState = pagerStateFS,
             player = player,
             playerUpdateTrigger = playerUpdateTrigger,
             appRunningInBackground = appRunningInBackground,
             playerContentVisible = playerContentVisible,
             swipeSensitivity = playerSwipeSensitivity,
             beyondViewportPageCount = if (
                 swipeAnimationNoThumbnail != SwipeAnimationNoThumbnail.Circle || rotateFullscreenArtwork()
             ) 1 else 0,
             settleDelayMillis = if (swipeAnimationNoThumbnail == SwipeAnimationNoThumbnail.Fade) 0L else 400L,
            rotateCover = rotateFullscreenArtwork,
             decorationsActive = decorationsActive,
             isPlaying = { isActuallyPlaying },
             fullCoverPresentation = fullCoverPresentation,
             expectsForegroundCover = expectsForegroundCover,
             visiblePlayerArtwork = visiblePlayerArtwork,
             mediaItemAt = { mediaItems.getOrNull(it) },
             coverUrl = routing.coverUrl,
             fullCoverPage = fullCoverPagerPage,
             blurredCover = fullscreenBlurredCover,
             pagerModifier = {
                 Modifier.background(colorPalette().background1)
                     .pointerInteropFilter {
                         circleOffsetY = it.y
                         false
                     }
             },
             coverModifier = { page, rotation ->
                 Modifier.playerFullscreenArtworkMotion(
                     pagerState = pagerStateFS,
                     page = page,
                     allowRotation = albumCoverRotation,
                     shouldRotate = { isShowingLyrics || showthumbnail },
                     rotation = rotation,
                     rotatingCoverScale = (screenHeight / screenWidth) + 0.5f,
                     swipeAnimation = swipeAnimationNoThumbnail,
                     showThumbnail = showthumbnail,
                     isDragged = isDraggedFS,
                     circleOriginY = { circleOffsetY },
                 )
                     .clip(uiRoundnessShape())
                     .clip(uiRoundnessShape())
             },
             pageLayout = { page, artwork ->
                 Box(
                     modifier = Modifier
                         .conditional(rotateFullscreenArtwork()) {
                             zIndex(if (page == pagerStateFS.currentPage) 1f else 0.9f)
                         }
                         .conditional(swipeAnimationNoThumbnail == SwipeAnimationNoThumbnail.Scale && isDraggedFS) {
                             graphicsLayer {
                                 scaleY = scaleAnimationFloat
                                 scaleX = scaleAnimationFloat
                             }
                         }
                 ) {
                     artwork()
                     if (swipeAnimationNoThumbnail == SwipeAnimationNoThumbnail.Scale && isDraggedFS) {
                        FullscreenDragPreview(
                            screenWidth, screenHeight, expandedplayer, isShowingStandaloneLyrics, page, previewControls,
                        )
                     }
                 }
             },
         )
         PlayerFullscreenArtworkVeil(playerGradientStartY, blurredVeilEnd, blurredVeilBase)
     }
}

private fun PlayerArtworkPreferences.rotatesFullscreen(overlays: PlayerOverlayState): Boolean =
    albumCoverRotationState.value && (overlays.showLyrics.value || showthumbnailState.value)

@Composable
private fun FullscreenDragPreview(
    screenWidth: Dp,
    screenHeight: Dp,
    expandedplayer: Boolean,
    isShowingStandaloneLyrics: Boolean,
    page: Int,
    previewControls: @Composable (Int) -> Unit,
) {
    Column {
        Spacer(
            modifier = Modifier
                // Match the portrait artwork slot when the player expands.
                .conditional(
                    screenWidth <= screenHeight / 2 && !expandedplayer && !isShowingStandaloneLyrics,
                ) { height(screenWidth) }
                .conditional(
                    screenWidth > screenHeight / 2 || expandedplayer || isShowingStandaloneLyrics,
                ) { weight(1f) },
        )

        Box(
            modifier = Modifier.conditional(!expandedplayer && !isShowingStandaloneLyrics) {
                weight(1f)
            },
        ) {
            previewControls(page)
        }
    }
}
