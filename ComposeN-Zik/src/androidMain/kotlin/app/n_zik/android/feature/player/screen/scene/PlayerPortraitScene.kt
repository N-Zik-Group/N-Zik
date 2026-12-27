package app.n_zik.android.feature.player.screen.scene

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import app.n_zik.android.data.settings.playerTimelineQualityKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.feature.player.screen.stats.playbackQualityText
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.first

import app.n_zik.android.design.glass.overlay.GlassOverlayHost
import app.n_zik.android.feature.player.components.layout.PlayerGlassBudgetLayout
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassBlock
import app.n_zik.android.feature.player.components.layout.PlayerPortraitInformationLayout
import app.n_zik.android.feature.player.components.queue.PlayerQueueDuration
import app.n_zik.android.feature.player.components.lyrics.LyricsScreen
import app.n_zik.android.feature.player.components.artwork.playerArtworkOverflowViewport
import app.n_zik.android.feature.player.components.artwork.playerCoverArtworkVisible
import app.n_zik.android.feature.player.components.layout.playerPortraitInformationGap
import app.n_zik.android.feature.player.components.layout.playerPortraitPrioritizesArtwork
import app.n_zik.android.feature.player.components.layout.playerPortraitUsesWeightedInformation
import app.n_zik.android.feature.player.components.artwork.playerStandaloneVisualizerVisible
import app.n_zik.android.feature.player.components.layout.playerThumbnailPadding
import app.n_zik.android.data.database.Database
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.design.theme.options.SwipeAnimationNoThumbnail
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.integration.nextvisualizer.views.NextVisualizerOverlay
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkGestures
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkRouting
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkTransition
import app.n_zik.android.feature.player.screen.artwork.PlayerCarouselArtworkState
import app.n_zik.android.feature.player.screen.artwork.PlayerPortraitArtworkCarousel
import app.n_zik.android.feature.player.screen.artwork.conditional
import app.n_zik.android.feature.player.screen.components.video.InlineMusicVideo
import app.n_zik.android.feature.player.screen.controls.PlayerHeaderActions
import app.n_zik.android.feature.player.screen.controls.PlayerLegacyVideoControl
import app.n_zik.android.feature.player.screen.controls.PlayerQueueDurationInformation
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayRendering
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.playback.controls.mediaItems
import app.n_zik.android.playback.controls.positionAndDurationState

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerPortraitScene(
    player: Player,
    mediaItem: MediaItem,
    queue: PlayerQueueObservation,
    transport: PlayerTransportState,
    artworkPreferences: PlayerArtworkPreferences,
    informationPreferences: PlayerInformationPreferences,
    overlays: PlayerOverlayState,
    overlayRendering: PlayerOverlayRendering,
    routing: PlayerArtworkRouting,
    transition: PlayerArtworkTransition,
    scene: PlayerSceneEnvironment,
    video: PlayerVideoState,
    gestures: PlayerArtworkGestures,
    backdrop: PlayerSceneBackdrop,
    header: PlayerHeaderActions,
    actions: PlayerSceneActions,
    slots: PlayerSceneSlots,
    carouselArtwork: PlayerCarouselArtworkState,
    controllerPreviewPage: Int?,
    expandedplayer: Boolean,
    isLandscape: Boolean,
    fullScreenArtwork: @Composable BoxScope.() -> Unit,
    standaloneCover: @Composable () -> Unit,
    animatedBackground: @Composable BoxScope.() -> Unit,
    surfaceModifier: @Composable (Boolean) -> Modifier,
    screenWidth: Dp,
    screenHeight: Dp,
    isDraggedFSState: State<Boolean>,
    windowInsets: WindowInsets,
    totalPlayTimes: PlayerQueueDuration,
) {
    val isDraggedFS by isDraggedFSState

    val thumbnailSizeDp by artworkPreferences.thumbnailSizeDpState
    var showthumbnail by artworkPreferences.showthumbnailState
    val playerType by artworkPreferences.playerTypeState
    val carousel by artworkPreferences.carouselState
    val clickLyricsText by artworkPreferences.clickLyricsTextState
    val thumbnailType by artworkPreferences.thumbnailTypeState
    val swipeAnimationNoThumbnail by artworkPreferences.swipeAnimationNoThumbnailState
    val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
    val lyricsShownOnCover = artworkPreferences.lyricsShownOnCover
    val queueDurationExpanded by informationPreferences.queueDurationExpandedState
    val showTotalTimeQueue by informationPreferences.showTotalTimeQueueState
    val textoutline by informationPreferences.textoutlineState
    val topPadding by informationPreferences.topPaddingState
    var isShowingLyrics by overlays.showLyrics
    var isShowingVisualizer by overlays.showVisualizer
    val isShowingStandaloneLyrics = overlayRendering.standaloneLyrics
    val mediaItems by queue.mediaItemsState
    val positionAndDurationState = transport.positionAndDuration
    val durationState = transport.duration
    val isBuffering = transport.isBuffering
    val coverOverlayPolicy = routing.coverOverlayPolicy
    val artworkTransitionRunning = transition.artworkTransitionRunning
    val glassSettings = scene.glassSettings
    val videoSession = video.session
    val showInlineVideo = video.showInlineVideo
    val deltaX = gestures.deltaX
    val disablePlayerHorizontalSwipe by gestures.disableHorizontalSwipe
    val artworkShadowOverflow = backdrop.artworkShadowOverflow
    val showTopActionsBar = header.showTopActionsBar
    val showLegacyVideoFallback = header.showLegacyVideoFallback
    val audioVideoAction = actions.audioVideoAction
    val thumbnailContent = slots.thumbnail

    Box {
        fullScreenArtwork()
        standaloneCover()
        animatedBackground()
        val prioritizePortraitArtwork = playerPortraitPrioritizesArtwork(
            playerCoverArtworkVisible(showthumbnail, isShowingLyrics, coverOverlayPolicy.lyricsOnCover,
                isShowingVisualizer, coverOverlayPolicy.visualizerOnCover), playerType)
        val weightedPortraitInformation = playerPortraitUsesWeightedInformation(
            expandedplayer, isShowingStandaloneLyrics, playerType, carousel, lyricsShownOnCover)
        PlayerGlassBudgetLayout(
            enabled = false,
            expandedCarousel = expandedplayer && carousel && playerType == PlayerType.Modern,
            reserveLowerContent = carousel && playerType == PlayerType.Modern,
            prioritizeArtwork = prioritizePortraitArtwork,
            expandInformation = weightedPortraitInformation,
            informationGap = playerPortraitInformationGap(),
            // Thumbnail's Modern style already has 8dp above and below its square.
            artworkVerticalPadding = if (playerType == PlayerType.Essential && thumbnailType == ThumbnailType.Modern)
                16.dp else 0.dp,
            modifier = surfaceModifier(true),


            header = {
                actions.topActions(topPadding)
            },
            artwork = {
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    // Use weight alone when expanded to keep the artwork slot size predictable.
                    .conditional((screenWidth <= (screenHeight / 2)) && (!expandedplayer && !isShowingStandaloneLyrics)) {height(screenWidth)}
                    .conditional((screenWidth > (screenHeight / 2)) || expandedplayer || isShowingStandaloneLyrics) {weight(1f)}
                    .playerArtworkOverflowViewport(artworkShadowOverflow)
            ) {

                  if (showInlineVideo && videoSession != null) {
                      InlineMusicVideo(
                          videoSession,
                          artworkPadding = playerThumbnailPadding(thumbnailSizeDp).takeIf { showthumbnail },
                          viewportOverlay = slots.inlineVideoOverlay,
                          onOpenNerds = slots.onOpenInlineVideoNerds,
                      ) {
                          thumbnailContent()
                      }
                  } else if (showthumbnail) {
                     if (playerCoverArtworkVisible(showthumbnail, isShowingLyrics, coverOverlayPolicy.lyricsOnCover, isShowingVisualizer, coverOverlayPolicy.visualizerOnCover)) {
                         if (playerType == PlayerType.Modern) {
                              PlayerPortraitArtworkCarousel(
                                  carouselArtwork, artworkPreferences, informationPreferences, gestures, backdrop,
                                  routing, header, expandedplayer, screenHeight,
                              )
                         } else {
                             thumbnailContent()
                         }
                     }
                  }

               val standaloneOverlayModifier = Modifier
                        .playerTrackSwipe(
                            player = player,
                            dragOffset = deltaX,
                            swipeEnabled = { !disablePlayerHorizontalSwipe },
                            threshold = { playerSwipeSensitivity.threshold },
                        )
               GlassOverlayHost(
                    active = isShowingStandaloneLyrics,
                    settings = glassSettings,
                    modifier = standaloneOverlayModifier,
                ) {
                    LyricsScreen(
                        mediaId = mediaItem.mediaId,
                        isDisplayed = isShowingStandaloneLyrics,
                        onDismiss = { isShowingLyrics = false },
                        ensureSongInserted = { Database.insertIgnore(mediaItem) },
                        mediaMetadataProvider = mediaItem::mediaMetadata,
                        durationProvider = player::getDuration,
                        isLandscape = isLandscape,
                        clickLyricsText = clickLyricsText,
                        onCover = false,
                        fadeHosted = true,
                    )
                }
               val standaloneVisualizer = playerStandaloneVisualizerVisible(
                    showthumbnail, isShowingVisualizer, coverOverlayPolicy.visualizerOnCover)
               GlassOverlayHost(
                    active = standaloneVisualizer,
                    settings = glassSettings,
                    modifier = standaloneOverlayModifier,
                    fadeDurationMillis = 500,
                ) {
                    NextVisualizerOverlay(isDisplayed = standaloneVisualizer, onCover = false, fadeHosted = true)
                }
            }

            },
            information = {
            PlayerInformationGlassBlock {
            PlayerPortraitInformationLayout(
                artworkPrioritized = prioritizePortraitArtwork,
                weightedControls = weightedPortraitInformation,
                above = {
                val showTimeSlot = !expandedplayer || !isShowingStandaloneLyrics || queueDurationExpanded
                val quality = playbackQualityText(mediaItem.mediaId, playerTimelineQualityKey)
                val showQuality by rememberPreference(playerTimelineQualityKey, true)
                if (showTimeSlot || showQuality) {
                    PlayerQueueDurationInformation(
                        totalPlayTimes.takeIf { showTimeSlot && showTotalTimeQueue },
                        textoutline,
                        quality, showQuality, mediaItem.mediaId,
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }, controls = {
                val standaloneOverlay = isShowingStandaloneLyrics ||
                    (isShowingVisualizer && !coverOverlayPolicy.visualizerOnCover)
                if (playerType == PlayerType.Essential || standaloneOverlay ||
                    !(swipeAnimationNoThumbnail == SwipeAnimationNoThumbnail.Scale && isDraggedFS)) {
                    val controllerItem = if (isShowingLyrics || isShowingVisualizer)
                        mediaItem else controllerPreviewPage?.let(mediaItems::getOrNull) ?: mediaItem
                    slots.controller(
                        controllerItem, Modifier.padding(vertical = 4.dp).fillMaxWidth(), isBuffering,
                        { positionAndDurationState.value.first }, { durationState.value },
                    )
                }
            }, below = { actions.actionsBar() })
          }
            }
        )
        PlayerLegacyVideoControl(
            audioVideoAction,
            !showTopActionsBar && showLegacyVideoFallback,
            artworkTransitionRunning,
            Modifier.align(Alignment.TopCenter)
                .padding(windowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal).asPaddingValues())
                .height(44.dp),
        )
    }
}
