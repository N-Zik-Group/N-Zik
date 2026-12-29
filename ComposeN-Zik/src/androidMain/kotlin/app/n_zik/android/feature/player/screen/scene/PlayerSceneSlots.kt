package app.n_zik.android.feature.player.screen.scene

import android.content.Context
import android.util.LruCache
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController

import app.n_zik.android.feature.player.dialog.ThumbnailLayoutControls
import app.n_zik.android.feature.player.components.artwork.PlayerCarouselGeometry
import app.n_zik.android.feature.player.components.artwork.playerCarouselCoverModifier
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkGestures
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkPaintState
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkRouting
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkTransition
import app.n_zik.android.feature.player.screen.artwork.PlayerCarouselPage
import app.n_zik.android.feature.player.screen.artwork.PreparedPlayerArtwork
import app.n_zik.android.feature.player.screen.controls.PlayerTrackInformation
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayRendering
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState
import app.n_zik.android.core.media.PlayerTrackLinks
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.playback.controls.mediaItems
import app.n_zik.android.playback.controls.playAtIndex
import app.n_zik.android.playback.controls.shouldBePlaying

internal class PlayerSceneSlots(
    val thumbnail: @Composable () -> Unit,
    val inlineVideoOverlay: @Composable BoxScope.() -> Unit,
    val onOpenInlineVideoNerds: (() -> Unit)?,
    val controller: @Composable (MediaItem, Modifier, Boolean, () -> Long, () -> Long) -> Unit,
    val carouselPage: @Composable (Int, PlayerCarouselGeometry, () -> Boolean) -> Unit,
)

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerThumbnailSlot(
    context: Context,
    player: Player,
    mediaItem: MediaItem,
    preview: Boolean,
    isLandscape: Boolean,
    track: PlayerTrackState,
    rotateState: MutableState<Boolean>,
    gestures: PlayerArtworkGestures,
    backdrop: PlayerSceneBackdrop,
    transition: PlayerArtworkTransition,
    artworkPreferences: PlayerArtworkPreferences,
    overlays: PlayerOverlayState,
    overlayRendering: PlayerOverlayRendering,
    scene: PlayerSceneEnvironment,
    routing: PlayerArtworkRouting,
    preparedArtwork: PreparedPlayerArtwork,
) {
    var isRotated by rotateState

    val effectRotationEnabled by artworkPreferences.effectRotationEnabledState
    val thumbnailSizeDp by artworkPreferences.thumbnailSizeDpState
    val thumbnailSizeLDp by artworkPreferences.thumbnailSizeLDpState
    var showthumbnail by artworkPreferences.showthumbnailState
    val playerType by artworkPreferences.playerTypeState
    val thumbnailTapEnabled by artworkPreferences.thumbnailTapEnabledState
    val thumbnailType by artworkPreferences.thumbnailTypeState
    val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
    var isShowingLyrics by overlays.showLyrics
    var isShowingVisualizer by overlays.showVisualizer
    val hasStatsCoverSlot = overlayRendering.hasStatsCoverSlot
    val statsAllowed = overlayRendering.statsAllowed
    val statsCoverAvailability = overlayRendering.statsCoverAvailability
    var isShowingStatsForNerds by overlayRendering.showStats
    var shouldBePlaying by track.shouldBePlayingState
    val decorationsActive = scene.decorationsActive
    val coverOverlayPolicy = routing.coverOverlayPolicy
    val visiblePlayerArtwork = routing.visiblePlayerArtwork
    val fullscreenPagerOwnsArtwork = routing.fullscreenPagerOwnsArtwork
    val thumbnailOwnsArtwork = routing.thumbnailOwnsArtwork
    val expectsForegroundCover = routing.expectsForegroundCover
    val coverOccurrence = preparedArtwork.coverOccurrence
    val holdBackgroundArtwork = preparedArtwork.holdBackgroundArtwork
    val disablePlayerHorizontalSwipe by gestures.disableHorizontalSwipe
    val backdropTransitioning = backdrop.backdropTransitioning
    val thumbnailTransition = transition.thumbnailTransition

    PlayerPortraitThumbnail(
        context = context,
        player = player,
        mediaItem = mediaItem,
        coverUrl = routing.coverUrl,
        isLandscape = isLandscape,
        showthumbnail = showthumbnail,
        thumbnailType = thumbnailType,
        thumbnailSizeDp = thumbnailSizeDp,
        thumbnailSizeLDp = thumbnailSizeLDp,
        playerType = playerType,
        isShowingLyrics = isShowingLyrics,
        lyricsOnCover = coverOverlayPolicy.lyricsOnCover,
        onShowLyrics = { isShowingLyrics = it },
        isShowingVisualizer = isShowingVisualizer,
        visualizerOnCover = coverOverlayPolicy.visualizerOnCover,
        onShowVisualizer = { isShowingVisualizer = it },
        visiblePlayerArtwork = visiblePlayerArtwork,
        thumbnailOwnsArtwork = thumbnailOwnsArtwork,
        fullscreenPagerOwnsArtwork = fullscreenPagerOwnsArtwork,
        prefetchAdjacentArtwork = !preview && visiblePlayerArtwork && thumbnailOwnsArtwork,
        prefetchAfterTransition = !holdBackgroundArtwork && !backdropTransitioning,
        thumbnailTransition = thumbnailTransition,
        decorationsActive = decorationsActive,
        expectsForegroundCover = expectsForegroundCover,
        coverOccurrence = coverOccurrence,
        onCoverSettled = preparedArtwork.onCoverSettled,
        thumbnailTapEnabled = thumbnailTapEnabled,
        isShowingStatsForNerds = { hasStatsCoverSlot && statsAllowed && isShowingStatsForNerds },
        statsCoverAvailability = statsCoverAvailability.takeIf { hasStatsCoverSlot },
        onShowStatsForNerds = { isShowingStatsForNerds = it },
        onDoubleTapRotation = { if (effectRotationEnabled) isRotated = !isRotated },
        swipeEnabled = { !disablePlayerHorizontalSwipe && playerType == PlayerType.Essential },
        threshold = { playerSwipeSensitivity.threshold },
        shouldBePlaying = shouldBePlaying,
    )
}

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerCarouselArtworkSlot(
    player: Player,
    mediaItem: MediaItem,
    pageIndex: Int,
    pagerState: PagerState,
    carouselGeometry: PlayerCarouselGeometry,
    showDragIndicator: () -> Boolean,
    queue: PlayerQueueObservation,
    isLandscape: Boolean,
    thumbnailControls: ThumbnailLayoutControls,
    showThumbnailOffsetDialogState: MutableState<Boolean>,
    backdrop: PlayerSceneBackdrop,
    artworkPreferences: PlayerArtworkPreferences,
    overlays: PlayerOverlayState,
    overlayRendering: PlayerOverlayRendering,
    scene: PlayerSceneEnvironment,
    routing: PlayerArtworkRouting,
    preparedArtwork: PreparedPlayerArtwork,
) {
    var showThumbnailOffsetDialog by showThumbnailOffsetDialogState

    var imageCoverSize by artworkPreferences.imageCoverSizeState
    val thumbnailTapEnabled by artworkPreferences.thumbnailTapEnabledState
    val showCoverThumbnailAnimation by artworkPreferences.showCoverThumbnailAnimationState
    val coverThumbnailAnimation by artworkPreferences.coverThumbnailAnimationState
    val carousel by artworkPreferences.carouselState
    val clickLyricsText by artworkPreferences.clickLyricsTextState
    val thumbnailType by artworkPreferences.thumbnailTypeState
    var isShowingLyrics by overlays.showLyrics
    var isShowingVisualizer by overlays.showVisualizer
    val hasStatsCoverSlot = overlayRendering.hasStatsCoverSlot
    val statsAllowed = overlayRendering.statsAllowed
    val statsCoverAvailability = overlayRendering.statsCoverAvailability
    var isShowingStatsForNerds by overlayRendering.showStats
    val decorationsActive = scene.decorationsActive
    val coverOverlayPolicy = routing.coverOverlayPolicy
    val visiblePlayerArtwork = routing.visiblePlayerArtwork
    val fullscreenPagerOwnsArtwork = routing.fullscreenPagerOwnsArtwork
    val carouselOwnsArtwork = routing.carouselOwnsArtwork
    val expectsForegroundCover = routing.expectsForegroundCover
    val targetCover = preparedArtwork.targetCover
    val coverOccurrence = preparedArtwork.coverOccurrence
    val artworkShadowOverflow = backdrop.artworkShadowOverflow
    val mediaItems by queue.mediaItemsState

    PlayerCarouselPage(
        pageIndex = pageIndex,
        pageItem = mediaItems.getOrNull(pageIndex),
        player = player,
        pagerState = pagerState,
        playingMediaId = mediaItem.mediaId,
        coverUrl = routing.coverUrl,
        publishArtworkColors = {
            visiblePlayerArtwork && carouselOwnsArtwork &&
                !fullscreenPagerOwnsArtwork && pageIndex == pagerState.currentPage
        },
        onArtworkDrawn = routing.onArtworkDrawn,
        isActiveCoverPage = { pageCover ->
            expectsForegroundCover && pageCover == targetCover &&
                pageIndex == player.currentMediaItemIndex && pageIndex == pagerState.currentPage
        },
        coverOccurrence = coverOccurrence,
        onCoverSettled = preparedArtwork.onCoverSettled,
        playingCover = targetCover,
        statsCoverAvailability = statsCoverAvailability.takeIf { hasStatsCoverSlot },
        isShowingStatsForNerds = { hasStatsCoverSlot && statsAllowed && isShowingStatsForNerds },
        onDismissStats = { isShowingStatsForNerds = false },
        isShowingLyrics = isShowingLyrics,
        lyricsOnCover = coverOverlayPolicy.lyricsOnCover,
        isShowingVisualizer = isShowingVisualizer,
        visualizerOnCover = coverOverlayPolicy.visualizerOnCover,
        onDismissLyrics = { isShowingLyrics = false },
        durationProvider = player::getDuration,
        clickLyricsText = clickLyricsText,
        isLandscape = isLandscape,
        coverModifier = {
            playerCarouselCoverModifier(
                pagerState = pagerState,
                page = pageIndex,
                geometry = carouselGeometry,
                carousel = carousel,
                thumbnailType = thumbnailType,
                showCoverThumbnailAnimation = showCoverThumbnailAnimation,
                shadowOverflow = artworkShadowOverflow,
                onTap = { page ->
                    if (page == pagerState.settledPage && thumbnailTapEnabled) {
                        if (isShowingVisualizer) isShowingVisualizer = false
                        isShowingLyrics = !isShowingLyrics
                    }
                    if (page != pagerState.settledPage) {
                        player.playAtIndex(page)
                    }
                },
                onLongClick = if (pageIndex == pagerState.settledPage && thumbnailControls.available) {
                    { showThumbnailOffsetDialog = true }
                } else null,
            )
        },
        showCoverThumbnailAnimation = showCoverThumbnailAnimation,
        imageCoverSize = imageCoverSize,
        decorationsActive = decorationsActive,
        coverThumbnailAnimation = coverThumbnailAnimation,
        showDragIndicator = showDragIndicator,
    )
}

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerTrackInformationSlot(
    displayItem: MediaItem,
    modifier: Modifier,
    isBuffering: Boolean,
    position: () -> Long,
    duration: () -> Long,
    mediaItem: MediaItem,
    currentLinks: PlayerTrackLinks,
    linkCache: LruCache<String, PlayerTrackLinks>,
    navController: NavController,
    onDismiss: () -> Unit,
    expandedplayer: Boolean,
    informationPreferences: PlayerInformationPreferences,
    track: PlayerTrackState,
    overlayRendering: PlayerOverlayRendering,
    scene: PlayerSceneEnvironment,
    preparedArtwork: PreparedPlayerArtwork,
    paint: PlayerArtworkPaintState,
) {
    val titleExpanded by informationPreferences.titleExpandedState
    val timelineExpanded by informationPreferences.timelineExpandedState
    val controlsExpanded by informationPreferences.controlsExpandedState
    var shouldBePlaying by track.shouldBePlayingState
    val isShowingStandaloneLyrics = overlayRendering.standaloneLyrics
    val blurAdjuster = scene.blurAdjuster
    val backgroundPalette = preparedArtwork.backgroundArtwork.palette
    val artworkAccent = paint.artworkAccent

    PlayerTrackInformation(
        displayItem = displayItem,
        currentMediaId = mediaItem.mediaId,
        currentLinks = currentLinks,
        linkCache = linkCache,
        navController = navController,
        onDismiss = onDismiss,
        blurAdjuster = blurAdjuster,
        expandedplayer = expandedplayer,
        titleExpanded = titleExpanded,
        timelineExpanded = timelineExpanded,
        controlsExpanded = controlsExpanded,
        isShowingStandaloneLyrics = isShowingStandaloneLyrics,
        shouldBePlaying = shouldBePlaying,
        backgroundPalette = backgroundPalette,
        artworkAccent = artworkAccent,
        modifier = modifier,
        isBuffering = isBuffering,
        position = position,
        duration = duration,
    )
}
