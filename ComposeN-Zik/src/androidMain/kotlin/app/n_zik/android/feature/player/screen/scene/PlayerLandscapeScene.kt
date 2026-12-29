package app.n_zik.android.feature.player.screen.scene

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.playerTimelineQualityKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.overlay.GlassOverlayHost
import app.n_zik.android.design.glass.overlay.hasOverlayContent
import app.n_zik.android.design.glass.overlay.rememberOverlayTransition
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.player.components.artwork.playerArtworkOverflowViewport
import app.n_zik.android.feature.player.components.artwork.playerCoverArtworkVisible
import app.n_zik.android.feature.player.components.layout.PlayerLandscapeColumns
import app.n_zik.android.feature.player.components.layout.PlayerLandscapeThumbnailFrame
import app.n_zik.android.feature.player.components.layout.playerLandscapeControlsMargin
import app.n_zik.android.feature.player.components.layout.playerThumbnailPadding
import app.n_zik.android.feature.player.components.lyrics.LyricsScreen
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.screen.artwork.PlayerLandscapeArtworkCarousel
import app.n_zik.android.feature.player.screen.artwork.conditional
import app.n_zik.android.feature.player.screen.components.video.InlineMusicVideo
import app.n_zik.android.feature.player.screen.controls.PlayerLegacyVideoControl
import app.n_zik.android.feature.player.screen.controls.PlayerQueueDurationInformation
import app.n_zik.android.feature.player.screen.stats.playbackQualityText
import app.n_zik.android.integration.nextvisualizer.views.NextVisualizerOverlay

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSceneContent.PlayerLandscapeScene(
    fullScreenArtwork: @Composable BoxScope.() -> Unit,
    standaloneCover: @Composable () -> Unit,
    animatedBackground: @Composable BoxScope.() -> Unit,
    surfaceModifier: @Composable (Boolean) -> Modifier,
) {
    val showLandscapeArtworkColumn = routing.showLandscapeArtworkColumn

    Box {
        fullScreenArtwork()
        standaloneCover()
        animatedBackground()
        PlayerLandscapeColumns(
            showArtworkColumn = showLandscapeArtworkColumn,
            modifier = surfaceModifier(false),
            artwork = { LandscapeArtwork(this@PlayerLandscapeScene) },
            controls = { LandscapeControls(this@PlayerLandscapeScene) },
        )
    }
}

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.LandscapeArtwork(content: PlayerSceneContent) {
    with(content) {
        val thumbnailSizeLDp by artworkPreferences.thumbnailSizeLDpState
        val showthumbnail by artworkPreferences.showthumbnailState
        val videoSession = video.session
        val showInlineVideo = video.showInlineVideo
        val thumbnailContent = slots.thumbnail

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
            LandscapeCover(content)
            LandscapeVisualizer()
            LandscapeLyrics(content)
        }
    }
}

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.LandscapeCover(content: PlayerSceneContent) {
    with(content) {
        val thumbnailSizeLDp by artworkPreferences.thumbnailSizeLDpState
        val showthumbnail by artworkPreferences.showthumbnailState
        val playerType by artworkPreferences.playerTypeState
        val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
        val isShowingLyrics by overlays.showLyrics
        val isShowingVisualizer by overlays.showVisualizer
        val landscapeStandaloneVisualizer = overlayRendering.standaloneVisualizer
        val landscapeModernVisualizerState = overlayRendering.landscapeModernVisualizer
        val coverOverlayPolicy = routing.coverOverlayPolicy
        val glassSettings = scene.glassSettings
        val deltaX = gestures.deltaX
        val disablePlayerHorizontalSwipe by gestures.disableHorizontalSwipe
        val artworkShadowOverflow = backdrop.artworkShadowOverflow
        val thumbnailContent = slots.thumbnail

        if (showthumbnail && playerType == PlayerType.Essential) {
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
    }
}

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSceneContent.LandscapeVisualizer() {
    val playerType by artworkPreferences.playerTypeState
    val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
    val landscapeStandaloneVisualizer = overlayRendering.standaloneVisualizer
    val landscapeEssentialVisualizerState = overlayRendering.landscapeEssentialVisualizer
    val glassSettings = scene.glassSettings
    val deltaX = gestures.deltaX
    val disablePlayerHorizontalSwipe by gestures.disableHorizontalSwipe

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
}

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.LandscapeLyrics(content: PlayerSceneContent) {
    with(content) {
        val clickLyricsText by artworkPreferences.clickLyricsTextState
        val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
        var isShowingLyrics by overlays.showLyrics
        val isShowingStandaloneLyrics = overlayRendering.standaloneLyrics
        val coverOverlayPolicy = routing.coverOverlayPolicy
        val deltaX = gestures.deltaX
        val disablePlayerHorizontalSwipe by gestures.disableHorizontalSwipe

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
}

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.LandscapeControls(content: PlayerSceneContent) {
    with(content) {
        val isShowingLyrics by overlays.showLyrics
        val isShowingVisualizer by overlays.showVisualizer
        val mediaItems by queue.mediaItemsState
        val positionAndDurationState = transport.positionAndDuration
        val durationState = transport.duration
        val isBuffering = transport.isBuffering
        val showLandscapeArtworkColumn = routing.showLandscapeArtworkColumn
        val artworkTransitionRunning = transition.artworkTransitionRunning
        val activeTopSlots = header.activeTopSlots
        val showLegacyVideoFallback = header.showLegacyVideoFallback
        val audioVideoAction = actions.audioVideoAction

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
        LandscapeControlOverlays(content)
        val controllerItem = if (!showLandscapeArtworkColumn || isShowingLyrics || isShowingVisualizer)
            mediaItem else controllerPreviewPage?.let(mediaItems::getOrNull) ?: mediaItem
        val showQuality by rememberPreference(playerTimelineQualityKey, true)
        if (showQuality) {
            val quality = playbackQualityText(controllerItem.mediaId, playerTimelineQualityKey)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PlayerQueueDurationInformation(null, false, quality, true, controllerItem.mediaId)
            }
        }
        slots.controller(
            controllerItem, Modifier.playerLandscapeControlsMargin().weight(1f), isBuffering,
            { positionAndDurationState.value.first }, { durationState.value },
        )
        actions.actionsBar()
    }
}

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.LandscapeControlOverlays(content: PlayerSceneContent) {
    with(content) {
        val clickLyricsText by artworkPreferences.clickLyricsTextState
        var isShowingLyrics by overlays.showLyrics
        val isShowingVisualizer by overlays.showVisualizer
        val showLandscapeArtworkColumn = routing.showLandscapeArtworkColumn
        val glassSettings = scene.glassSettings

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
    }
}
