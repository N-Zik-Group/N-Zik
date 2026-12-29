package app.n_zik.android.feature.player.screen.artwork

import android.view.Window
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableIntState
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

import app.n_zik.android.appRunningInBackground
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.design.glass.artwork.GlassArtwork
import app.n_zik.android.design.glass.artwork.rememberGlassArtwork
import app.n_zik.android.design.theme.options.ThumbnailCoverType
import app.n_zik.android.feature.player.components.artwork.CarouselButtonNavigation
import app.n_zik.android.feature.player.components.artwork.PlayerCoverOverlayPolicy
import app.n_zik.android.feature.player.components.artwork.playerCoverArtworkVisible
import app.n_zik.android.feature.player.components.artwork.playerCoverOverlayPolicy
import app.n_zik.android.feature.player.components.artwork.shouldWaitForPlayerBackdrop
import app.n_zik.android.feature.player.components.layout.playerLandscapeArtworkColumnVisible
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState
import app.n_zik.android.feature.player.screen.scene.PlayerArtworkPreferences
import app.n_zik.android.feature.player.screen.scene.PlayerSceneEnvironment
import app.n_zik.android.playback.controls.mediaItems
import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.playback.utils.playPreviousIfAvailable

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
    val playerType by artworkPreferences.playerTypeState
    val carousel by artworkPreferences.carouselState
    val presentation = artworkPresentation(artworkPreferences, overlays, isLandscape, expandedplayer, showInlineVideo)
    val (showLandscapeArtworkColumn, coverOverlayPolicy, coverArtworkVisible, fullCoverPresentation,
        showFullScreenArtworkPager) = presentation
    val artworkPreviewPage = previewPage(
        showFullScreenArtworkPager, pagerStateFS, playerType, showLandscapeArtworkColumn,
        coverArtworkVisible, pagerState,
    )
    val currentSwipedMediaItem = artworkPreviewPage
        ?.takeIf { !fullCoverPresentation }
        ?.let(mediaItems::getOrNull) ?: mediaItem
    val playingArtwork = rememberGlassArtwork(player)
    val visiblePlayerArtwork = playerContentVisible && !appRunningInBackground
    val (fullscreenPagerOwnsArtwork, carouselOwnsArtwork, thumbnailOwnsArtwork) =
        presentation.ownership(playerType, showInlineVideo, isLandscape)
    val expandedArtworkStack = carouselOwnsArtwork && carousel && expandedplayer
    val carouselButtonScope = rememberCoroutineScope()
    val carouselButtons = remember(player, pagerState) { CarouselButtonNavigation(player, pagerState, carouselButtonScope) }
    val carouselPagerMountedState = remember(pagerState) { mutableStateOf(false) }
    val previewCarouselNavigation = rememberButtonNavigation(
        player, pagerState, carouselButtons, carouselButtonScope, carouselPagerMountedState,
        carouselOwnsArtwork && visiblePlayerArtwork && !overlays.showLyrics.value,
        playerType == PlayerType.Essential && visiblePlayerArtwork && !showInlineVideo,
    )
    DisposableEffect(carouselButtons) { onDispose { carouselButtons.cancel() } }
    val carouselArtworkRevisionState = remember(expandedArtworkStack) { mutableIntStateOf(0) }
    val drawsArtwork = artworkPreferences.drawsCover(carouselOwnsArtwork)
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
        { drawn -> reportCarouselArtworkDrawn(drawn, expandedArtworkStack, carouselArtworkRevisionState) },
        thumbnailOwnsArtwork,
        hasForegroundArtwork,
        expectsForegroundCover,
        colorArtworkItem,
        previewCarouselNavigation,
        playingArtwork::urlFor,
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

@Immutable
private data class ArtworkPresentation(
    val showLandscapeArtworkColumn: Boolean,
    val overlayPolicy: PlayerCoverOverlayPolicy,
    val coverArtworkVisible: Boolean,
    val fullCoverPresentation: Boolean,
    val showFullScreenArtworkPager: Boolean,
)

@Composable
private fun artworkPresentation(
    artworkPreferences: PlayerArtworkPreferences,
    overlays: PlayerOverlayState,
    isLandscape: Boolean,
    expandedplayer: Boolean,
    showInlineVideo: Boolean,
): ArtworkPresentation {
    val showvisthumbnail by artworkPreferences.showvisthumbnailState
    val showthumbnail by artworkPreferences.showthumbnailState
    val playerType by artworkPreferences.playerTypeState
    val playerBackgroundColors by artworkPreferences.playerBackgroundColorsState
    val albumCoverRotation by artworkPreferences.albumCoverRotationState
    val thumbnailType by artworkPreferences.thumbnailTypeState
    val lyricsShownOnCover = artworkPreferences.lyricsShownOnCover
    val isShowingLyrics by overlays.showLyrics
    val isShowingVisualizer by overlays.showVisualizer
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
    return ArtworkPresentation(
        showLandscapeArtworkColumn, coverOverlayPolicy, coverArtworkVisible,
        fullCoverPresentation, showFullScreenArtworkPager,
    )
}

private fun previewPage(
    showFullScreenArtworkPager: Boolean,
    pagerStateFS: PagerState,
    playerType: PlayerType,
    showLandscapeArtworkColumn: Boolean,
    coverArtworkVisible: Boolean,
    pagerState: PagerState,
): Int? = when {
    showFullScreenArtworkPager -> pagerStateFS.currentPage
    playerType == PlayerType.Modern && showLandscapeArtworkColumn && coverArtworkVisible -> pagerState.currentPage
    else -> null
}

private fun GlassArtwork?.urlFor(item: MediaItem?): String? =
    this?.takeIf { it.mediaId == item?.mediaId }?.uri ?: item?.mediaMetadata?.artworkUri?.toString()

@UnstableApi
@Composable
private fun rememberButtonNavigation(
    player: Player,
    pagerState: PagerState,
    carouselButtons: CarouselButtonNavigation,
    carouselButtonScope: CoroutineScope,
    carouselPagerMountedState: State<Boolean>,
    allowMotion: Boolean,
    deferSkip: Boolean,
): (Boolean) -> Boolean {
    val carouselPagerMounted by carouselPagerMountedState
    val carouselButtonMotion by rememberUpdatedState(allowMotion)
    val deferMinimalButtonSkip by rememberUpdatedState(deferSkip)
    return remember(carouselButtons, player) {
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
}

private fun reportCarouselArtworkDrawn(
    drawn: MutableState<Boolean>,
    expandedArtworkStack: Boolean,
    revision: MutableIntState,
) {
    if (drawn.value) return
    drawn.value = true
    // A newly visible neighbor can change the pixels behind already measured controls.
    if (expandedArtworkStack) revision.intValue++
}

private fun PlayerArtworkPreferences.drawsCover(carouselOwnsArtwork: Boolean): Boolean {
    val coverThumbnailAnimation by coverThumbnailAnimationState
    return !showCoverThumbnailAnimationState.value || (
        coverThumbnailAnimation != ThumbnailCoverType.CD &&
            (coverThumbnailAnimation != ThumbnailCoverType.Vinyl || !carouselOwnsArtwork || imageCoverSizeState.value > 0f)
        )
}

@Immutable
private data class ArtworkOwnership(val fullscreen: Boolean, val carousel: Boolean, val thumbnail: Boolean)

private fun ArtworkPresentation.ownership(
    playerType: PlayerType,
    showInlineVideo: Boolean,
    isLandscape: Boolean,
): ArtworkOwnership {
    val fullscreenPagerOwnsArtwork = showFullScreenArtworkPager && !fullCoverPresentation
    val carouselOwnsArtwork = !showInlineVideo && playerType == PlayerType.Modern &&
        showLandscapeArtworkColumn && coverArtworkVisible &&
        (!isLandscape || !fullCoverPresentation) && !fullscreenPagerOwnsArtwork
    val thumbnailOwnsArtwork = !showInlineVideo && playerType == PlayerType.Essential &&
        showLandscapeArtworkColumn && coverArtworkVisible
    return ArtworkOwnership(fullscreenPagerOwnsArtwork, carouselOwnsArtwork, thumbnailOwnsArtwork)
}
