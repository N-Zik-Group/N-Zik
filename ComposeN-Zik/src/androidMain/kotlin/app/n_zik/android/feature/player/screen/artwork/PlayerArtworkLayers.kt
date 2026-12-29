package app.n_zik.android.feature.player.screen.artwork

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.player.components.background.BlurAdjuster
import app.n_zik.android.feature.player.components.background.PlayerM3EOccurrences
import app.n_zik.android.feature.player.components.background.canSkipStandalonePlayerCover
import app.n_zik.android.feature.player.components.background.m3ePlaybackIsActive
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState
import app.n_zik.android.feature.player.screen.scene.PlayerArtworkPreferences
import app.n_zik.android.feature.player.screen.scene.PlayerSceneBackdrop
import app.n_zik.android.feature.player.screen.scene.PlayerSceneEnvironment
import app.n_zik.android.feature.player.screen.scene.PlayerTrackState
import app.n_zik.android.feature.player.screen.scene.PlayerTransportState
import app.n_zik.android.feature.player.screen.scene.playerTrackSwipe

internal class PlayerArtworkLayers(
    val containerModifier: Modifier,
    val playerForegroundClip: Modifier,
    val fullCoverPagerPage: @Composable () -> Unit,
    val fullscreenBlurredCover: @Composable (String, String?, Boolean, Boolean, @Composable () -> Modifier) -> Unit,
    val standaloneCover: @Composable () -> Unit,
)

internal class PlayerArtworkGestures(
    val deltaX: MutableState<Float>,
    val disableHorizontalSwipe: State<Boolean>,
)

@Composable
internal fun Modifier.conditional(
    condition: Boolean,
    modifier: @Composable Modifier.() -> Modifier,
): Modifier = if (condition) then(modifier(Modifier)) else this

@UnstableApi
@Composable
internal fun rememberPlayerArtworkLayers(
    player: Player,
    artworkPreferences: PlayerArtworkPreferences,
    overlays: PlayerOverlayState,
    scene: PlayerSceneEnvironment,
    backdrop: PlayerSceneBackdrop,
    preparedArtwork: PreparedPlayerArtwork,
    paint: PlayerArtworkPaintState,
    routing: PlayerArtworkRouting,
    gestures: PlayerArtworkGestures,
    playerGradientStartYState: State<Float>,
    color: ColorPalette,
    backdropViewport: MutableState<IntSize>,
    backdropFill: MutableState<IntSize>,
): PlayerArtworkLayers {
    val playerGradientStartY by playerGradientStartYState
    val showthumbnail by artworkPreferences.showthumbnailState
    val playerType by artworkPreferences.playerTypeState
    val noblur by artworkPreferences.noblurState
    val playerBackgroundColors by artworkPreferences.playerBackgroundColorsState
    val blackgradient by artworkPreferences.blackgradientState
    val albumCoverRotation by artworkPreferences.albumCoverRotationState
    val playerSwipeSensitivity by artworkPreferences.playerSwipeSensitivityState
    val isShowingLyrics by overlays.showLyrics
    val isShowingVisualizer by overlays.showVisualizer
    val blurAdjuster = scene.blurAdjuster
    val actions = CoverInteractions(artworkPreferences, overlays, blurAdjuster, artworkPreferences.lyricsShownOnCover)
    val blurredVeilEnd = backdrop.blurredVeilEnd
    val blurredVeilBase = backdrop.blurredVeilBase
    val artworkPaint = paint.artworkPaint
    val displayedSwatches = paint.displayedSwatches
    val deltaX = gestures.deltaX
    val disablePlayerHorizontalSwipe by gestures.disableHorizontalSwipe

    var containerModifier = Modifier
        .padding(bottom = 0.dp)
    var playerForegroundClip: Modifier = Modifier

    val fullCoverPagerPage: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().playerArtworkGestures(actions::onArtworkTap, actions::onArtworkDoubleTap, actions::onArtworkLongPress))
    }
    val fullscreenBlurredCover: @Composable (
        thumbnailUrl: String,
        presentationMediaId: String?,
        publishArtworkColors: Boolean,
        allowOwnRotation: Boolean,
        coverModifier: @Composable () -> Modifier,
    ) -> Unit = { thumbnailUrl, presentationMediaId, publishArtworkColors, allowOwnRotation, coverModifier ->
        PlayerBlurredCover(
            scene, backdrop, preparedArtwork, paint,
            thumbnailUrl = thumbnailUrl,
            fullscreenPresentationMediaId = presentationMediaId,
            publishArtworkColors = publishArtworkColors,
            captureBackdrop = false,
            allowOwnRotation = allowOwnRotation,
            blurAdjuster = blurAdjuster,
            showThumbnail = showthumbnail,
            noBlur = noblur,
            isShowingLyrics = isShowingLyrics,
            isShowingVisualizer = isShowingVisualizer,
            modifier = coverModifier().playerArtworkGestures(actions::onArtworkTap, actions::onArtworkDoubleTap, actions::onArtworkLongPress),
        )
    }

    if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor &&
        (playerType == PlayerType.Essential || (showthumbnail && !albumCoverRotation))
    ) {
        // Contrast sampling also captures the background without optical Glass.
        // Keep the cached clip after the capture boundary in both cases.
        playerForegroundClip = Modifier.clip(uiRoundnessShape())
        containerModifier = containerModifier
            .playerBlurredControlGestures(
                blurredVeilEnd, playerGradientStartY, blurredVeilBase,
                actions::onArtworkTap, actions::onArtworkDoubleTap, actions::onArtworkLongPress,
            )
            .playerTrackSwipe(
                player = player,
                dragOffset = deltaX,
                swipeEnabled = { !disablePlayerHorizontalSwipe && playerType == PlayerType.Essential },
                threshold = { playerSwipeSensitivity.threshold },
                tolerateDetachedSurface = true,
            )
    } else {
        containerModifier = containerModifier.playerStaticArtworkBackground(
            playerBackgroundColors, color, artworkPaint, displayedSwatches, { blackgradient },
        )
    }

    val standaloneCover: @Composable () -> Unit = {
        val skipStandaloneCover = canSkipStandalonePlayerCover(
            routing.hasForegroundArtwork, paint.hasOpaqueFlatFill, backdropViewport.value, backdropFill.value,
        )
        if (!skipStandaloneCover) PlayerBlurredCover(
            scene, backdrop, preparedArtwork, paint,
            thumbnailUrl = preparedArtwork.backgroundArtwork.coverUrl.orEmpty(),
            committedRevision = preparedArtwork.backgroundArtwork.coverRevision,
            publishArtworkColors = routing.visiblePlayerArtwork && !routing.fullscreenPagerOwnsArtwork &&
                !routing.carouselOwnsArtwork && !routing.thumbnailOwnsArtwork,
            blurAdjuster = blurAdjuster,
            showThumbnail = showthumbnail,
            noBlur = noblur,
            isShowingLyrics = isShowingLyrics,
            isShowingVisualizer = isShowingVisualizer,
        )
    }
    return PlayerArtworkLayers(containerModifier, playerForegroundClip, fullCoverPagerPage, fullscreenBlurredCover, standaloneCover)
}

@Composable
internal fun BoxScope.AnimatedPlayerBackgroundLayer(
    backdrop: PlayerSceneBackdrop,
    paint: PlayerArtworkPaintState,
    artworkPreferences: PlayerArtworkPreferences,
    scene: PlayerSceneEnvironment,
    color: ColorPalette,
    preparedArtwork: PreparedPlayerArtwork,
    track: PlayerTrackState,
    transport: PlayerTransportState,
    m3eOccurrences: PlayerM3EOccurrences,
) {
    val m3eAlwaysShowShapes by artworkPreferences.m3eAlwaysShowShapesState
    val decorationsVisible = scene.decorationsVisible
    val decorationsActive = scene.decorationsActive
    val capturePlayerBackground = backdrop.capturePlayerBackground
    val animatedGradientBackdrop = backdrop.animatedGradientBackdrop
    val gradientType = paint.gradientType
    val gradientFade = paint.gradientFade
    val targetFluidColors = paint.targetFluidColors
    val artworkPaint = paint.artworkPaint
    val displayedSwatches = paint.displayedSwatches
    val coverSwatches = preparedArtwork.coverSwatches
    var isActuallyPlaying by track.isActuallyPlayingState
    val playbackState by transport.playbackState

    val backdrop = animatedGradientBackdrop ?: return
    PlayerAnimatedBackground(
        backdrop = backdrop,
        capturePlayerBackground = capturePlayerBackground,
        gradientFade = gradientFade,
        decorationsActive = decorationsActive,
        m3eRendered = decorationsVisible,
        m3eAlwaysShowShapes = m3eAlwaysShowShapes,
        color = color,
        targetFluidColors = targetFluidColors,
        artworkPaint = artworkPaint,
        isActuallyPlaying = { isActuallyPlaying },
        shouldPlayM3E = { m3ePlaybackIsActive(playbackState, isActuallyPlaying) },
        coverSwatches = coverSwatches,
        coverGradientColor = preparedArtwork::coverGradientColor,
        m3eOccurrences = m3eOccurrences,
        m3eBurstGradient = gradientType,
        displayedSwatches = displayedSwatches,
    )
}

@UnstableApi
@Composable
private fun PlayerBlurredCover(
    scene: PlayerSceneEnvironment,
    backdrop: PlayerSceneBackdrop,
    preparedArtwork: PreparedPlayerArtwork,
    paint: PlayerArtworkPaintState,
    thumbnailUrl: String,
    blurAdjuster: BlurAdjuster,
    showThumbnail: Boolean,
    noBlur: Boolean,
    isShowingLyrics: Boolean,
    isShowingVisualizer: Boolean,
    modifier: Modifier = Modifier,
    captureBackdrop: Boolean = true,
    publishArtworkColors: Boolean = false,
    allowOwnRotation: Boolean = scene.decorationsActive,
    committedRevision: Long? = null,
    fullscreenPresentationMediaId: String? = null,
) {
    val backgroundArtwork = preparedArtwork.backgroundArtwork
    val backdropOwnsPresentation = paint.backdropOwnsPresentation
    val capturePlayerBackground = backdrop.capturePlayerBackground
    val playerCoverBackground = backdrop.playerCoverBackground
    val waitForBlurredCover = scene.waitForBlurredCover
    var presentedBackdrop by scene.presentedBackdropState
    var settledBackdrop by scene.settledBackdropState
    val presentationMediaId = fullscreenPresentationMediaId
        ?: backgroundArtwork.mediaId.takeIf { captureBackdrop && backdropOwnsPresentation }
    PlayerBlurredCoverArtwork(
        thumbnailUrl, blurAdjuster, showThumbnail, noBlur, isShowingLyrics,
        isShowingVisualizer, modifier, publishArtworkColors,
        captureLayer = playerCoverBackground.takeIf { capturePlayerBackground && captureBackdrop },
        allowOwnRotation = allowOwnRotation,
        committedRevision = committedRevision,
        presentationMediaId = presentationMediaId,
        onArtworkPresented = when {
            fullscreenPresentationMediaId != null -> { identity -> preparedArtwork.presentedCover.value = identity }
            presentationMediaId != null -> { identity -> presentedBackdrop = identity }
            else -> null
        },
        onBackdropSettled = if (captureBackdrop && waitForBlurredCover) {
            { settledBackdrop = it }
        } else null,
    )
}

private class CoverInteractions(
    artworkPreferences: PlayerArtworkPreferences,
    overlays: PlayerOverlayState,
    private val blurAdjuster: BlurAdjuster,
    private val lyricsShownOnCover: Boolean,
) {
    private val thumbnailTapEnabled by artworkPreferences.thumbnailTapEnabledState
    private var showthumbnail by artworkPreferences.showthumbnailState
    private val showvisthumbnail by artworkPreferences.showvisthumbnailState
    private val noblur by artworkPreferences.noblurState
    private var isShowingLyrics by overlays.showLyrics
    private var isShowingVisualizer by overlays.showVisualizer

    fun onArtworkTap() {
        if (thumbnailTapEnabled && !showthumbnail) {
            if (isShowingVisualizer) isShowingVisualizer = false
            isShowingLyrics = !isShowingLyrics
        }
    }

    fun onArtworkDoubleTap() {
        if (!lyricsShownOnCover && !showvisthumbnail) showthumbnail = !showthumbnail
    }

    fun onArtworkLongPress() {
        blurAdjuster.isActive = showthumbnail || (isShowingLyrics && !isShowingVisualizer) || !noblur
    }
}
