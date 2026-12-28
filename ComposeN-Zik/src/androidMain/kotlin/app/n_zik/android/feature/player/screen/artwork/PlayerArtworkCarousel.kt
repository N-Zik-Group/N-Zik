package app.n_zik.android.feature.player.screen.artwork

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.appRunningInBackground
import app.n_zik.android.feature.player.components.artwork.PlayerArtworkPageKeys
import app.n_zik.android.feature.player.components.artwork.PlayerCarouselGeometry
import app.n_zik.android.feature.player.components.artwork.PlayerVerticalArtworkPager
import app.n_zik.android.feature.player.components.artwork.animatePlayerCarouselDp
import app.n_zik.android.feature.player.components.artwork.animatePlayerCarouselGeometry
import app.n_zik.android.feature.player.components.artwork.playerArtworkOverflowFade
import app.n_zik.android.feature.player.components.layout.playerThumbnailPadding
import app.n_zik.android.feature.player.components.slide.CAROUSEL_SETTLE_DURATION_MS
import app.n_zik.android.feature.player.components.slide.flingBehaviorFor
import app.n_zik.android.feature.player.components.slide.landscapeCarouselDrag
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.feature.player.screen.controls.PlayerHeaderActions
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState
import app.n_zik.android.feature.player.screen.scene.PlayerArtworkPreferences
import app.n_zik.android.feature.player.screen.scene.PlayerInformationPreferences
import app.n_zik.android.feature.player.screen.scene.PlayerSceneBackdrop
import app.n_zik.android.design.layout.modifiers.VerticalfadingEdge2

internal class PlayerCarouselArtworkState(
    val state: PagerState,
    val player: Player,
    val playerUpdateTrigger: Int,
    val playerContentVisible: Boolean,
    val isDragged: State<Boolean>,
    val pageKeys: PlayerArtworkPageKeys,
    val timeline: State<Timeline>,
    val page: @Composable (Int, PlayerCarouselGeometry, () -> Boolean) -> Unit,
)

private fun carouselPageSpacing(percent: Int, height: Dp, carousel: Boolean, size: Dp): Dp {
    val inset = if (carousel) 3 * size else 2 * size
    return percent * 0.01 * height - inset
}

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BoxWithConstraintsScope.PlayerLandscapeArtworkCarousel(
    carouselArtwork: PlayerCarouselArtworkState,
    artworkPreferences: PlayerArtworkPreferences,
    informationPreferences: PlayerInformationPreferences,
    gestures: PlayerArtworkGestures,
    backdrop: PlayerSceneBackdrop,
    routing: PlayerArtworkRouting,
    header: PlayerHeaderActions,
    expandedplayer: Boolean,
    overlays: PlayerOverlayState,
) {
    val thumbnailSizeLDp by artworkPreferences.thumbnailSizeLDpState
    var thumbnailSpacingL by artworkPreferences.thumbnailSpacingLState
    var thumbnailFade by artworkPreferences.thumbnailFadeState
    var thumbnailFadeEx by artworkPreferences.thumbnailFadeExState
    val fadingedge by artworkPreferences.fadingedgeState
    val carousel by artworkPreferences.carouselState
    val carouselSize by artworkPreferences.carouselSizeState
    val thumbnailType by artworkPreferences.thumbnailTypeState
    val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
    val carouselButtons = routing.carouselButtons
    var carouselPagerMounted by routing.carouselPagerMountedState
    var isShowingLyrics by overlays.showLyrics
    val disablePlayerHorizontalSwipe by gestures.disableHorizontalSwipe
    val artworkShadowOverflow = backdrop.artworkShadowOverflow
    val showTopActionsBar = header.showTopActionsBar
    val topPadding by informationPreferences.topPaddingState
    val pagerState = carouselArtwork.state
    val player = carouselArtwork.player
    val playerUpdateTrigger = carouselArtwork.playerUpdateTrigger
    val playerContentVisible = carouselArtwork.playerContentVisible
    val isDragged by carouselArtwork.isDragged
    val carouselPageKeys = carouselArtwork.pageKeys
    val queueTimeline by carouselArtwork.timeline

    val fling = flingBehaviorFor(pagerState, sensitivity = playerSwipeSensitivity, snapDurationMillis = CAROUSEL_SETTLE_DURATION_MS)
    val animatePageSpacing by animatePlayerCarouselDp(
        if (expandedplayer) carouselPageSpacing(thumbnailSpacingL.toInt(), maxHeight, carousel, carouselSize.size.dp)
        else 10.dp,
        viewportWidth = maxWidth,
        label = "landscapeCarouselSpacing",
    )
     val animatePadding by animatePlayerCarouselDp(
         if (expandedplayer) carouselSize.size.dp else playerThumbnailPadding(thumbnailSizeLDp, landscape = true),
         viewportWidth = maxWidth,
         label = "landscapeCarouselPadding",
     )
     // Animate the edge fade strength so it does not flash on expand/back.
     val playerCoverEdgeFade by animateFloatAsState(
         if (expandedplayer) thumbnailFadeEx else thumbnailFade,
         label = "coverEdgeFade",
     )
     val carouselGeometry = animatePlayerCarouselGeometry(
         width = maxWidth,
         height = maxHeight,
         padding = animatePadding,
         pageSpacing = animatePageSpacing,
         compactStack = expandedplayer && carousel,
     )

     pagerState.AttachPlayerArtworkPager(
         player,
         playerUpdateTrigger,
         appRunningInBackground,
         playerContentVisible,
         carouselButtons = carouselButtons,
         skipAnimation = isShowingLyrics,
     )
    DisposableEffect(pagerState) {
       carouselPagerMounted = true
       onDispose { carouselPagerMounted = false }
    }
    PlayerVerticalArtworkPager(
       state = pagerState,
       key = { page -> carouselPageKeys.key(queueTimeline, page) },
       geometry = carouselGeometry,
       viewportHeight = maxHeight,
       flingBehavior = fling,
       userScrollEnabled = expandedplayer || !disablePlayerHorizontalSwipe,
       modifier = Modifier
           .landscapeCarouselDrag(pagerState, playerSwipeSensitivity)
           .padding(
               all = (if (thumbnailType == ThumbnailType.Modern) -(10.dp) else 0.dp).coerceAtLeast(
                   0.dp
               )
           )
           .playerArtworkOverflowFade(artworkShadowOverflow, fadingedge && carousel, playerCoverEdgeFade * 0.05f)
           .conditional(fadingedge && !carousel) {
               VerticalfadingEdge2(
                   fade = playerCoverEdgeFade * 0.05f,
                   showTopActionsBar, topPadding, expandedplayer,
               )
           }
       ) {

       carouselArtwork.page(
           it, carouselGeometry,
           { isDragged },
       )
    }
}

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BoxWithConstraintsScope.PlayerPortraitArtworkCarousel(
    carouselArtwork: PlayerCarouselArtworkState,
    artworkPreferences: PlayerArtworkPreferences,
    informationPreferences: PlayerInformationPreferences,
    gestures: PlayerArtworkGestures,
    backdrop: PlayerSceneBackdrop,
    routing: PlayerArtworkRouting,
    header: PlayerHeaderActions,
    expandedplayer: Boolean,
    screenHeight: Dp,
) {
    val thumbnailSizeDp by artworkPreferences.thumbnailSizeDpState
    var thumbnailSpacing by artworkPreferences.thumbnailSpacingState
    var thumbnailFade by artworkPreferences.thumbnailFadeState
    var thumbnailFadeEx by artworkPreferences.thumbnailFadeExState
    val fadingedge by artworkPreferences.fadingedgeState
    val carousel by artworkPreferences.carouselState
    val carouselSize by artworkPreferences.carouselSizeState
    val thumbnailType by artworkPreferences.thumbnailTypeState
    val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
    val carouselButtons = routing.carouselButtons
    var carouselPagerMounted by routing.carouselPagerMountedState
    val disablePlayerHorizontalSwipe by gestures.disableHorizontalSwipe
    val artworkShadowOverflow = backdrop.artworkShadowOverflow
    val showTopActionsBar = header.showTopActionsBar
    val topPadding by informationPreferences.topPaddingState
    val pagerState = carouselArtwork.state
    val player = carouselArtwork.player
    val playerUpdateTrigger = carouselArtwork.playerUpdateTrigger
    val playerContentVisible = carouselArtwork.playerContentVisible
    val isDragged by carouselArtwork.isDragged
    val carouselPageKeys = carouselArtwork.pageKeys
    val queueTimeline by carouselArtwork.timeline

    val fling = flingBehaviorFor(pagerState, sensitivity = playerSwipeSensitivity, snapDurationMillis = CAROUSEL_SETTLE_DURATION_MS)

    pagerState.AttachPlayerArtworkPager(
        player,
        playerUpdateTrigger,
        appRunningInBackground,
        playerContentVisible,
        carouselButtons = carouselButtons,
    )

    val animatePageSpacing by animatePlayerCarouselDp(
        if (expandedplayer) carouselPageSpacing(thumbnailSpacing.toInt(), screenHeight, carousel, carouselSize.size.dp)
        else 10.dp,
        viewportWidth = maxWidth,
        label = "portraitCarouselSpacing",
    )

    val animatePadding by animatePlayerCarouselDp(
       if (expandedplayer) carouselSize.size.dp else playerThumbnailPadding(thumbnailSizeDp),
       viewportWidth = maxWidth,
       label = "portraitCarouselPadding",
    )
    // Animate the edge fade strength so it does not flash on expand/back.
    val playerCoverEdgeFade by animateFloatAsState(
       if (expandedplayer) thumbnailFadeEx else thumbnailFade,
       label = "coverEdgeFade",
    )
    val carouselGeometry = animatePlayerCarouselGeometry(
      width = maxWidth,
      height = maxHeight,
      padding = animatePadding,
      pageSpacing = animatePageSpacing,
      compactStack = expandedplayer && carousel,
    )
    if (carouselGeometry.pageSize > carouselGeometry.coverPadding * 2) {
    DisposableEffect(pagerState) {
      carouselPagerMounted = true
      onDispose { carouselPagerMounted = false }
    }
    PlayerVerticalArtworkPager(
      state = pagerState,
      key = { page -> carouselPageKeys.key(queueTimeline, page) },
      geometry = carouselGeometry,
      viewportHeight = maxHeight,
      flingBehavior = fling,
      userScrollEnabled = expandedplayer || !disablePlayerHorizontalSwipe,
      modifier = Modifier
          .padding(
              all = (if (expandedplayer) 0.dp else if (thumbnailType == ThumbnailType.Modern) -(10.dp) else 0.dp).coerceAtLeast(
                  0.dp
              )
          )
          .playerArtworkOverflowFade(artworkShadowOverflow, fadingedge && carousel, playerCoverEdgeFade * 0.05f)
          .conditional(fadingedge && !carousel) {
              VerticalfadingEdge2(fade = playerCoverEdgeFade*0.05f,showTopActionsBar,topPadding,expandedplayer)
          }
    ){

      carouselArtwork.page(
          it, carouselGeometry,
          { isDragged && expandedplayer },
      )
    }
    }
}
