package app.n_zik.android.ui.screens.player.scene

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.first

import app.n_zik.android.components.glass.overlay.GlassOverlayHost
import app.n_zik.android.components.glass.overlay.hasOverlayContent
import app.n_zik.android.components.glass.overlay.rememberOverlayTransition
import app.n_zik.android.components.player.layout.PlayerLandscapeColumns
import app.n_zik.android.components.player.layout.PlayerLandscapeThumbnailFrame
import app.n_zik.android.components.player.lyrics.LyricsScreen
import app.n_zik.android.components.player.artwork.playerArtworkOverflowViewport
import app.n_zik.android.components.player.artwork.playerCoverArtworkVisible
import app.n_zik.android.components.player.layout.playerLandscapeControlsMargin
import app.n_zik.android.components.player.layout.playerThumbnailPadding
import app.n_zik.android.core.database.Database
import app.n_zik.android.enums.player.PlayerType
import app.n_zik.android.extensions.nextvisualizer.views.NextVisualizerOverlay
import app.n_zik.android.ui.screens.player.artwork.PlayerArtworkGestures
import app.n_zik.android.ui.screens.player.artwork.PlayerArtworkRouting
import app.n_zik.android.ui.screens.player.artwork.PlayerArtworkTransition
import app.n_zik.android.ui.screens.player.artwork.PlayerCarouselArtworkState
import app.n_zik.android.ui.screens.player.artwork.PlayerLandscapeArtworkCarousel
import app.n_zik.android.ui.screens.player.artwork.conditional
import app.n_zik.android.ui.screens.player.components.InlineMusicVideo
import app.n_zik.android.ui.screens.player.controls.PlayerHeaderActions
import app.n_zik.android.ui.screens.player.controls.PlayerLegacyVideoControl
import app.n_zik.android.ui.screens.player.overlay.PlayerOverlayRendering
import app.n_zik.android.ui.screens.player.overlay.PlayerOverlayState
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.utils.configuration.isLandscape
import app.n_zik.android.utils.player.mediaItems
import app.n_zik.android.utils.player.positionAndDurationState

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerLandscapeScene(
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
) {
    val thumbnailSizeLDp by artworkPreferences.thumbnailSizeLDpState
    var showthumbnail by artworkPreferences.showthumbnailState
    val playerType by artworkPreferences.playerTypeState
    val clickLyricsText by artworkPreferences.clickLyricsTextState
    val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
    var isShowingLyrics by overlays.showLyrics
    var isShowingVisualizer by overlays.showVisualizer
    val isShowingStandaloneLyrics = overlayRendering.standaloneLyrics
    val landscapeStandaloneVisualizer = overlayRendering.standaloneVisualizer
    val landscapeModernVisualizerState = overlayRendering.landscapeModernVisualizer
    val landscapeEssentialVisualizerState = overlayRendering.landscapeEssentialVisualizer
    val mediaItems by queue.mediaItemsState
    val positionAndDurationState = transport.positionAndDuration
    val durationState = transport.duration
    val isBuffering = transport.isBuffering
    val showLandscapeArtworkColumn = routing.showLandscapeArtworkColumn
    val coverOverlayPolicy = routing.coverOverlayPolicy
    val artworkTransitionRunning = transition.artworkTransitionRunning
    val glassSettings = scene.glassSettings
    val videoSession = video.session
    val showInlineVideo = video.showInlineVideo
    val deltaX = gestures.deltaX
    val disablePlayerHorizontalSwipe by gestures.disableHorizontalSwipe
    val artworkShadowOverflow = backdrop.artworkShadowOverflow
    val activeTopSlots = header.activeTopSlots
    val showLegacyVideoFallback = header.showLegacyVideoFallback
    val audioVideoAction = actions.audioVideoAction
    val thumbnailContent = slots.thumbnail

    Box {
        fullScreenArtwork()
        standaloneCover()
        animatedBackground()
        PlayerLandscapeColumns(
            showArtworkColumn = showLandscapeArtworkColumn,
            modifier = surfaceModifier(false),
            artwork = {
                if (showInlineVideo && videoSession != null) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        InlineMusicVideo(
                            videoSession,
                            artworkPadding = playerThumbnailPadding(thumbnailSizeLDp, landscape = true)
                                .takeIf { showthumbnail },
                            viewportShape = uiRoundnessShape(),
                            viewportOverlay = slots.inlineVideoOverlay,
                            onOpenNerds = slots.onOpenInlineVideoNerds,
                        ) {
                            thumbnailContent()
                        }
                    }
                } else {
                if (showthumbnail && (playerType == PlayerType.Essential)) {
                    PlayerLandscapeThumbnailFrame(
                        contentPadding = playerThumbnailPadding(thumbnailSizeLDp, landscape = true),
                        artworkVisible = playerCoverArtworkVisible(showthumbnail, isShowingLyrics,
                            coverOverlayPolicy.lyricsOnCover, isShowingVisualizer, coverOverlayPolicy.visualizerOnCover),
                    ) {
                        thumbnailContent()
                    }
                }
                if (playerType == PlayerType.Modern && (playerCoverArtworkVisible(showthumbnail, isShowingLyrics, coverOverlayPolicy.lyricsOnCover, isShowingVisualizer, coverOverlayPolicy.visualizerOnCover) || landscapeStandaloneVisualizer || landscapeModernVisualizerState.hasOverlayContent)) {
                    BoxWithConstraints(
                         contentAlignment = Alignment.Center,
                         modifier = Modifier
                             .weight(1f)
                             .playerArtworkOverflowViewport(artworkShadowOverflow)
                     ) {
                         if (playerCoverArtworkVisible(showthumbnail, isShowingLyrics, coverOverlayPolicy.lyricsOnCover, isShowingVisualizer, coverOverlayPolicy.visualizerOnCover)) {
                              PlayerLandscapeArtworkCarousel(
                                  carouselArtwork, artworkPreferences, informationPreferences, gestures, backdrop,
                                  routing, header, expandedplayer, overlays,
                              )
                         }
                        if (landscapeModernVisualizerState.hasOverlayContent) {
                            GlassOverlayHost(
                                active = landscapeStandaloneVisualizer, settings = glassSettings,
                                fadeDurationMillis = 500, transitionState = landscapeModernVisualizerState,
                                modifier = Modifier
                                    .playerTrackSwipe(
                                        player = player,
                                        dragOffset = deltaX,
                                        swipeEnabled = { !disablePlayerHorizontalSwipe && playerType == PlayerType.Essential },
                                        threshold = { playerSwipeSensitivity.threshold },
                                    )
                            ) {
                                NextVisualizerOverlay(
                                    isDisplayed = landscapeStandaloneVisualizer, onCover = false, fadeHosted = true
                                )
                            }
                        }
                    }
                }
                if (landscapeEssentialVisualizerState.hasOverlayContent) {
                    GlassOverlayHost(
                        active = landscapeStandaloneVisualizer, settings = glassSettings,
                        fadeDurationMillis = 500, transitionState = landscapeEssentialVisualizerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .playerTrackSwipe(
                                player = player,
                                dragOffset = deltaX,
                                swipeEnabled = { !disablePlayerHorizontalSwipe && playerType == PlayerType.Essential },
                                threshold = { playerSwipeSensitivity.threshold },
                            )
                    ) {
                        NextVisualizerOverlay(
                                isDisplayed = landscapeStandaloneVisualizer, onCover = false, fadeHosted = true
                            )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .conditional(isShowingStandaloneLyrics) { weight(1f) }
                        .navigationBarsPadding()
                ){
                    if (!coverOverlayPolicy.lyricsOnCover) {
                        LyricsScreen(
                            mediaId = mediaItem.mediaId,
                            isDisplayed = isShowingLyrics,
                            onDismiss = {
                                    isShowingLyrics = false
                            },
                            ensureSongInserted = { Database.insertIgnore( mediaItem ) },
                            size = 1000.dp,
                            mediaMetadataProvider = mediaItem::mediaMetadata,
                            durationProvider = player::getDuration,
                            isLandscape = isLandscape,
                            clickLyricsText = clickLyricsText,
                            onCover = false,
                            modifier = Modifier
                                .playerTrackSwipe(
                                    player = player,
                                    dragOffset = deltaX,
                                    swipeEnabled = { !disablePlayerHorizontalSwipe },
                                    threshold = { playerSwipeSensitivity.threshold },
                                )
                        )
                    }
                }
                }
            }, controls = {
                if (activeTopSlots) {
                    actions.topActions(false)
                } else {
                    PlayerLegacyVideoControl(
                        audioVideoAction,
                        showLegacyVideoFallback,
                        artworkTransitionRunning,
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    )
                }
                val landscapeLyricsState = rememberOverlayTransition(isShowingLyrics && !showLandscapeArtworkColumn)
                val landscapeVisualizerState = rememberOverlayTransition(isShowingVisualizer && !showLandscapeArtworkColumn)
                if (!showLandscapeArtworkColumn &&
                    (landscapeLyricsState.hasOverlayContent || landscapeVisualizerState.hasOverlayContent)) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        GlassOverlayHost(isShowingLyrics, glassSettings, transitionState = landscapeLyricsState) {
                            LyricsScreen(
                                mediaId = mediaItem.mediaId,
                                isDisplayed = isShowingLyrics,
                                onDismiss = { isShowingLyrics = false },
                                ensureSongInserted = { Database.insertIgnore(mediaItem) },
                                size = 1000.dp,
                                mediaMetadataProvider = mediaItem::mediaMetadata,
                                durationProvider = player::getDuration,
                                isLandscape = isLandscape,
                                clickLyricsText = clickLyricsText,
                                onCover = false,
                                fadeHosted = true,
                            )
                        }
                        GlassOverlayHost(isShowingVisualizer, glassSettings, fadeDurationMillis = 500,
                            transitionState = landscapeVisualizerState) {
                            NextVisualizerOverlay(isDisplayed = isShowingVisualizer, onCover = false, fadeHosted = true)
                        }
                    }
                }
                val controllerItem = if (!showLandscapeArtworkColumn || isShowingLyrics || isShowingVisualizer)
                    mediaItem else controllerPreviewPage?.let(mediaItems::getOrNull) ?: mediaItem
                slots.controller(
                    controllerItem, Modifier.playerLandscapeControlsMargin().weight(1f), isBuffering,
                    { positionAndDurationState.value.first }, { durationState.value },
                )
                actions.actionsBar()
            }
        )
    }
}
