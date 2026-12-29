package app.n_zik.android.feature.player.screen.scene

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.onGloballyPositioned

import app.n_zik.android.appRunningInBackground
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCombinedBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.surfaces.LocalForegroundSourcePalette
import app.n_zik.android.design.glass.material.surfaces.LocalNeutralForegroundTransition
import app.n_zik.android.design.glass.material.surfaces.LocalPlayerFollowsPaletteInk
import app.n_zik.android.design.glass.material.surfaces.LocalPlayerGlyphCorrection
import app.n_zik.android.design.glass.material.surfaces.LocalSurfaceBackdropColor
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.rememberNeutralForegroundForSurface
import app.n_zik.android.design.glass.overlay.LocalGlassOverlayBackdrop
import app.n_zik.android.design.glass.overlay.glassPlayerSceneSource
import app.n_zik.android.design.glass.overlay.glassSceneOverlayBackdrop
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassArtworkTint
import app.n_zik.android.design.glass.policy.LocalGlassOpticsEnabled
import app.n_zik.android.design.glass.policy.LocalGlassOpticsTransitionProgress
import app.n_zik.android.design.glass.policy.LocalGlassUnderlayCovered
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.glass.queue.usesQueueToolbarGlass
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.theme.PlayerSystemBarAppearance
import app.n_zik.android.design.theme.options.AnimatedGradient
import app.n_zik.android.design.theme.paletteDarkness
import app.n_zik.android.feature.player.components.artwork.LocalCarouselButtonNavigation
import app.n_zik.android.feature.player.components.artwork.LocalPlayerPaletteTransitioning
import app.n_zik.android.feature.player.components.artwork.PlayerArtworkShadowOverflow
import app.n_zik.android.feature.player.components.artwork.PlayerCoverFrame
import app.n_zik.android.feature.player.components.artwork.PlayerCoverIdentity
import app.n_zik.android.feature.player.components.artwork.rememberPlayerArtworkControlsBackdrop
import app.n_zik.android.feature.player.components.artwork.rememberPlayerArtworkShadowOverflow
import app.n_zik.android.feature.player.components.background.BlurAdjuster
import app.n_zik.android.feature.player.components.background.GlassPlayerBackground
import app.n_zik.android.feature.player.components.background.LocalPlayerArtworkUnderControls
import app.n_zik.android.feature.player.components.background.LocalPlayerBackdropSampling
import app.n_zik.android.feature.player.components.background.PlayerBackdropSampling
import app.n_zik.android.feature.player.components.background.PlayerFluidColors
import app.n_zik.android.feature.player.components.background.rememberGlassPlayerBackground
import app.n_zik.android.feature.player.components.background.rememberPlayerBackdropSampling
import app.n_zik.android.feature.player.components.background.rememberPlayerDecorationsActive
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.PlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.playerTransportGeometryHost
import app.n_zik.android.feature.player.components.information.LocalPlayerTitleArtworkTransitionRunning
import app.n_zik.android.feature.player.components.layout.LocalPlayerSheetGlassTransition
import app.n_zik.android.feature.player.components.layout.playerGlassSceneCaptureActive
import app.n_zik.android.feature.player.components.layout.playerGlassSourceCaptureActive
import app.n_zik.android.feature.player.components.layout.rememberPlayerControlsGlassSource
import app.n_zik.android.feature.player.components.layout.rememberPlayerSheetGlassTransition
import app.n_zik.android.feature.player.components.queue.playerQueueOpticsEnabled
import app.n_zik.android.feature.player.components.queue.playerQueueUnderlayCovered
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkPaintState
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkRouting
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkTransition
import app.n_zik.android.feature.player.screen.artwork.PreparedPlayerArtwork
import app.n_zik.android.feature.player.screen.components.video.LocalPlayerMusicVideo

internal class PlayerSceneEnvironment(
    val playerExpanded: Boolean,
    val decorationsVisible: Boolean,
    val decorationsActive: Boolean,
    val blurAdjuster: BlurAdjuster,
    val waitForBlurredCover: Boolean,
    val presentedBackdropState: MutableState<PlayerCoverIdentity?>,
    val settledBackdropState: MutableState<PlayerCoverFrame<Painter>?>,
    val playerUnderlayCovered: Boolean,
    val playerTransition: State<Float>,
    val glassSettings: GlassSettings,
    val inheritedOpticsEnabled: Boolean,
    val inheritedUnderlayCovered: Boolean,
    val queuePanelVisibleState: MutableState<Boolean>,
    val queueFullyCoveringState: MutableState<Boolean>,
)

@Composable
internal fun rememberPlayerSceneEnvironment(
    playerSheetState: PlayerSheetState,
    playerContentVisible: Boolean,
    playerBackgroundColors: PlayerBackgroundColors,
    isLandscape: Boolean,
): PlayerSceneEnvironment {
    val glassSettings = rememberGlassSettings()
    val inheritedOpticsEnabled = LocalGlassOpticsEnabled.current
    val inheritedUnderlayCovered = LocalGlassUnderlayCovered.current
    val queuePanelVisibleState = remember { mutableStateOf(false) }
    val isQueuePanelVisible by queuePanelVisibleState
    val queueFullyCoveringState = remember { mutableStateOf(false) }
    val isQueueFullyCovering by queueFullyCoveringState
    val playerUnderlayCovered = playerQueueUnderlayCovered(inheritedUnderlayCovered, isQueuePanelVisible, isQueueFullyCovering)
    val playerExpanded = playerSheetState.isExpanded
    val decorationsVisible = playerContentVisible && !appRunningInBackground && !playerUnderlayCovered
    val decorationsActive = rememberPlayerDecorationsActive(playerExpanded && decorationsVisible)
    val playerTransition = LocalPlayerSheetGlassTransition.current
        ?: rememberPlayerSheetGlassTransition(playerSheetState)
    val blurAdjuster = BlurAdjuster()
    val waitForBlurredCover = playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor
    val presentedBackdropState = remember(waitForBlurredCover, isLandscape) { mutableStateOf<PlayerCoverIdentity?>(null) }
    val settledBackdropState = remember(waitForBlurredCover) { mutableStateOf<PlayerCoverFrame<Painter>?>(null) }

    return PlayerSceneEnvironment(
        playerExpanded,
        decorationsVisible,
        decorationsActive,
        blurAdjuster,
        waitForBlurredCover,
        presentedBackdropState,
        settledBackdropState,
        playerUnderlayCovered,
        playerTransition,
        glassSettings,
        inheritedOpticsEnabled,
        inheritedUnderlayCovered,
        queuePanelVisibleState,
        queueFullyCoveringState,
    )
}

internal class PlayerSceneBackdrop(
    val backdropTransitioning: Boolean,
    val capturePlayerBackground: Boolean,
    val playerBackground: GlassPlayerBackground,
    val playerCoverBackground: LayerBackdrop,
    val animatedGradientBackdrop: LayerBackdrop?,
    val artworkShadowOverflow: PlayerArtworkShadowOverflow,
    val artworkControlsSource: Backdrop,
    val backgroundSampling: PlayerBackdropSampling,
    val playerVisibleBackdrop: LayerBackdrop,
    val queuePlayerBackdrop: LayerBackdrop,
    val capturePlayerScene: Boolean,
    val captureQueueUnderlay: Boolean,
    val captureGlassSource: Boolean,
    val blurredVeilEnd: Color,
    val blurredVeilBase: Color,
)

@Composable
internal fun rememberPlayerSceneBackdrop(
    playerSheetState: PlayerSheetState,
    playerContentVisible: Boolean,
    showQueue: Boolean,
    isLandscape: Boolean,
    color: ColorPalette,
    artworkPreferences: PlayerArtworkPreferences,
    routing: PlayerArtworkRouting,
    preparedArtwork: PreparedPlayerArtwork,
    scene: PlayerSceneEnvironment,
    transition: PlayerArtworkTransition,
    paint: PlayerArtworkPaintState,
    pagerState: PagerState,
): PlayerSceneBackdrop {
    val colorPaletteMode by artworkPreferences.colorPaletteModeState
    val playerBackgroundColors by artworkPreferences.playerBackgroundColorsState
    val blackgradient by artworkPreferences.blackgradientState
    val bottomgradient by artworkPreferences.bottomgradientState
    val expandedArtworkStack = routing.expandedArtworkStack
    val carouselArtworkRevision by routing.carouselArtworkRevisionState
    val backgroundArtwork = preparedArtwork.backgroundArtwork
    val coverColors = backgroundArtwork.display?.colors
    val playerExpanded = scene.playerExpanded
    val blurAdjuster = scene.blurAdjuster
    val waitForBlurredCover = scene.waitForBlurredCover
    val settledBackdrop by scene.settledBackdropState
    val playerUnderlayCovered = scene.playerUnderlayCovered
    val playerTransition = scene.playerTransition
    val glassSettings = scene.glassSettings
    val inheritedOpticsEnabled = scene.inheritedOpticsEnabled
    val isQueuePanelVisible by scene.queuePanelVisibleState
    val gradientType = paint.gradientType
    val usesAnimatedBackground = paint.usesAnimatedBackground
    val targetFluidColors = paint.targetFluidColors
    val targetSwatches = paint.targetSwatches
    val sampledTheme = paint.sampledTheme
    val sampledCoverBackground = paint.sampledCoverBackground

    // Key the recording to the final palette. Animated values would restart the sampler every frame.
    val contrastDecisionKey = listOf(backgroundArtwork.mediaId, backgroundArtwork.coverUrl, backgroundArtwork.coverRevision,
        coverColors, sampledCoverBackground, targetFluidColors, targetSwatches,
        isLandscape, playerBackgroundColors, sampledTheme?.background0, sampledTheme?.background1, sampledTheme?.background2,
        sampledTheme?.background3, sampledTheme?.background4, sampledTheme?.accent,
        colorPaletteMode, gradientType, blackgradient, bottomgradient,
        blurAdjuster.strength, blurAdjuster.backdrop, settledBackdrop, carouselArtworkRevision)
    var contrastDecisionReady by remember(contrastDecisionKey, playerContentVisible) { mutableStateOf(false) }
    val renderedBackdropReady = renderedBackgroundReady(
        waitForBlurredCover, expandedArtworkStack, transition, preparedArtwork, pagerState,
    )
    val backdropTransitioning = backdropIsTransitioning(paint, color, renderedBackdropReady)
    val canSamplePlayer = playerExpanded && playerContentVisible && !appRunningInBackground && !playerUnderlayCovered
    val samplePlayerBackground = canSamplePlayer && !backdropTransitioning
    val captureGlassSource = playerGlassSourceCaptureActive(
        glassSettings, playerTransition, inheritedOpticsEnabled)
    val capturePlayerBackground = (samplePlayerBackground && !contrastDecisionReady) || captureGlassSource
    val playerBackground = rememberGlassPlayerBackground()
    val playerCoverBackground = rememberLayerBackdrop()
    val animatedGradientBackdrop = if (usesAnimatedBackground) rememberLayerBackdrop() else null
    val playerControlsBackdrop = if (animatedGradientBackdrop != null)
        rememberCombinedBackdrop(playerCoverBackground, animatedGradientBackdrop, playerBackground.backdrop)
    else rememberCombinedBackdrop(playerCoverBackground, playerBackground.backdrop)
    val controlsSource = rememberPlayerControlsGlassSource(playerControlsBackdrop)
    val artworkShadowOverflow = rememberPlayerArtworkShadowOverflow()
    // Glass and contrast must see the same passive layer when covers extend behind the controls.
    val artworkControlsSource = rememberPlayerArtworkControlsBackdrop(
        controlsSource, artworkShadowOverflow, captureGlassSource || expandedArtworkStack,
    )
    val provisionalCoverSurface = rememberProvisionalSurface(playerBackgroundColors, color, paint)
    val backgroundSampling = rememberPlayerBackdropSampling(artworkControlsSource, samplePlayerBackground,
        contrastDecisionKey,
        provisionalSurface = provisionalCoverSurface,
        renderedBackgroundReady = renderedBackdropReady,
        retainSettledContrast = waitForBlurredCover,
    )
    SideEffect { contrastDecisionReady = backgroundSampling.finished }
    val queueNavigationSurface = if (isQueuePanelVisible && !usesQueueToolbarGlass()) color.background1 else null
    PlayerSystemBarAppearance(active = playerSheetState.isExpanded && playerContentVisible,
        sampling = backgroundSampling, fallbackSurface = color.background0,
        navigationSurfaceOverride = queueNavigationSurface)
    val playerVisibleBackdrop = rememberLayerBackdrop()
    val queuePlayerBackdrop = rememberLayerBackdrop()
    val capturePlayerScene = playerGlassSceneCaptureActive(glassSettings, playerSheetState.isExpanded, captureGlassSource)
    val captureQueueUnderlay = capturePlayerScene && (showQueue || isQueuePanelVisible)
    val (blurredVeilEnd, blurredVeilBase) = blurredVeilColors(waitForBlurredCover, bottomgradient, isLandscape)

    return PlayerSceneBackdrop(
        backdropTransitioning,
        capturePlayerBackground,
        playerBackground,
        playerCoverBackground,
        animatedGradientBackdrop,
        artworkShadowOverflow,
        artworkControlsSource,
        backgroundSampling,
        playerVisibleBackdrop,
        queuePlayerBackdrop,
        capturePlayerScene,
        captureQueueUnderlay,
        captureGlassSource,
        blurredVeilEnd,
        blurredVeilBase,
    )
}

@Composable
internal fun PlayerSceneBackdrop(
    playerSheetState: PlayerSheetState,
    color: ColorPalette,
    routing: PlayerArtworkRouting,
    scene: PlayerSceneEnvironment,
    transition: PlayerArtworkTransition,
    paint: PlayerArtworkPaintState,
    backdrop: PlayerSceneBackdrop,
    content: @Composable BoxScope.() -> Unit,
) {
    val expandedArtworkStack = routing.expandedArtworkStack
    val previewCarouselNavigation = routing.previewCarouselNavigation
    val blurAdjuster = scene.blurAdjuster
    val waitForBlurredCover = scene.waitForBlurredCover
    val playerUnderlayCovered = scene.playerUnderlayCovered
    val playerTransition = scene.playerTransition
    val inheritedOpticsEnabled = scene.inheritedOpticsEnabled
    val isQueuePanelVisible by scene.queuePanelVisibleState
    val artworkTransitionRunning = transition.artworkTransitionRunning
    val gradientType = paint.gradientType
    val usesAnimatedBackground = paint.usesAnimatedBackground
    val gradientSettled = paint.gradientSettled
    val artworkGlass = paint.artworkGlass
    val artworkControlsSource = backdrop.artworkControlsSource
    val backgroundSampling = backdrop.backgroundSampling
    val playerVisibleBackdrop = backdrop.playerVisibleBackdrop
    val video = LocalPlayerMusicVideo.current
    val videoCoversPlayer = video?.selected == true && video.fullscreen
    val capturePlayerScene = backdrop.capturePlayerScene
    val captureGlassSource = backdrop.captureGlassSource

    CompositionLocalProvider(
        LocalCarouselButtonNavigation provides previewCarouselNavigation,
        LocalGlassArtworkTint provides artworkGlass,
        LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() },
        LocalGlassOpticsEnabled provides playerQueueOpticsEnabled(inheritedOpticsEnabled, isQueuePanelVisible),
        LocalGlassOpticsTransitionProgress provides playerTransition,
        LocalGlassUnderlayCovered provides playerUnderlayCovered,
        LocalGlassBackdrop provides artworkControlsSource,
        LocalSurfaceBackdropColor provides null,
        LocalPlayerBackdropSampling provides backgroundSampling,
        LocalPlayerGlyphCorrection provides backgroundSampling.glyphCorrectionProgress,
        LocalPlayerArtworkUnderControls provides (expandedArtworkStack || waitForBlurredCover && blurAdjuster.strength <= 0f),
        LocalPlayerFollowsPaletteInk provides (usesAnimatedBackground && gradientSettled && !expandedArtworkStack &&
            (gradientType == AnimatedGradient.M3EMorphingTheme || gradientType == AnimatedGradient.M3EMorphingCover)),
        LocalForegroundSourcePalette provides color,
        LocalGlassMaterialSource provides artworkControlsSource,
        LocalGlassContainerBackdrop provides artworkControlsSource,
        LocalGlassOverlayBackdrop provides if (capturePlayerScene && playerSheetState.isExpanded) playerVisibleBackdrop
            else if (captureGlassSource) glassSceneOverlayBackdrop(playerVisibleBackdrop) else LocalGlassOverlayBackdrop.current,
    ) {

        val informationSettings = rememberGlassSettings(GlassScope.PlayerHeader)
        val informationFilm = if (informationSettings.usesGlassMaterial(GlassArea.ActionButtons))
            glassFilmColor(informationSettings.forArea(GlassArea.ActionButtons), null, menu = false) else Color.Transparent
        val commonNeutral = rememberNeutralForegroundForSurface {
            backgroundSampling.foregroundSurface?.let { effectiveSurfaceColor(it, informationFilm) }
        }
        CompositionLocalProvider(LocalNeutralForegroundTransition provides commonNeutral,
            LocalPlayerTitleArtworkTransitionRunning provides artworkTransitionRunning) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .playerTransportGeometryHost()
                    .onGloballyPositioned { backgroundSampling.coordinates = it }
                    .glassPlayerSceneSource(playerVisibleBackdrop, active = capturePlayerScene,
                        fullyCovering = playerSheetState.isExpanded && !videoCoversPlayer)
            ) {
                content()
            }
        }
    }
}

private fun renderedBackgroundReady(
    waitForBlurredCover: Boolean,
    expandedArtworkStack: Boolean,
    transition: PlayerArtworkTransition,
    preparedArtwork: PreparedPlayerArtwork,
    pagerState: PagerState,
): Boolean? {
    val backgroundArtworkPager = transition.backgroundArtworkPager
    val settledArtworkMatches = transition.settledArtworkMatches
    return when {
        waitForBlurredCover -> settledArtworkMatches && backgroundArtworkPager?.isScrollInProgress != true
        expandedArtworkStack -> !preparedArtwork.waitingForCover && !pagerState.isScrollInProgress
        else -> null
    }
}

@Composable
private fun backdropIsTransitioning(
    paint: PlayerArtworkPaintState,
    color: ColorPalette,
    renderedBackdropReady: Boolean?,
): Boolean {
    val sampledTheme = paint.sampledTheme
    return !paint.gradientSettled || !paint.backdropSettled || (sampledTheme != null && color != sampledTheme) ||
        renderedBackdropReady == false || !paint.paletteReady || LocalPlayerPaletteTransitioning.current
}

@Composable
private fun rememberProvisionalSurface(
    playerBackgroundColors: PlayerBackgroundColors,
    color: ColorPalette,
    paint: PlayerArtworkPaintState,
): State<Color?> {
    val gradientType = paint.gradientType
    val usesAnimatedBackground = paint.usesAnimatedBackground
    val gradientSettled = paint.gradientSettled
    val usesCoverFluidGradient = paint.usesCoverFluidGradient
    val artworkPaint = paint.artworkPaint
    val usesFlatCoverBackground =
        playerBackgroundColors == PlayerBackgroundColors.CoverColor ||
        playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient
    val usesFlatThemeBackground = playerBackgroundColors == PlayerBackgroundColors.ThemeColor
    val usesThemeFluidGradient = usesAnimatedBackground &&
        (gradientType == AnimatedGradient.FluidThemeColorGradient || gradientType == AnimatedGradient.M3EMorphingTheme)
    val displayedThemeSurface = rememberUpdatedState(
        when {
            usesThemeFluidGradient && gradientSettled ->
                PlayerFluidColors(color.background0, color.background2, color.background1, color.accent).centerSurface()
            usesFlatThemeBackground -> color.background1
            else -> null
        },
    )
    val provisionalCoverSurface = remember(
        artworkPaint, usesCoverFluidGradient, usesFlatCoverBackground, usesFlatThemeBackground, gradientSettled,
    ) {
        derivedStateOf {
            when {
                usesCoverFluidGradient && gradientSettled -> artworkPaint.value.fluid?.centerSurface()
                usesFlatCoverBackground -> artworkPaint.value.surface
                else -> displayedThemeSurface.value
            }
        }
    }
    return provisionalCoverSurface
}

@Composable
private fun blurredVeilColors(
    waitForBlurredCover: Boolean,
    bottomgradient: Boolean,
    isLandscape: Boolean,
): Pair<Color, Color> {
    val blurredVeil = if (waitForBlurredCover && bottomgradient)
        lerp(Color.White, Color.Black, paletteDarkness()) else Color.Transparent
    val blurredVeilEnd = blurredVeil.copy(alpha = blurredVeil.alpha * if (isLandscape) .8f else .75f)
    val blurredVeilBase = if (isLandscape) blurredVeil.copy(alpha = blurredVeil.alpha * .25f) else Color.Transparent
    return blurredVeilEnd to blurredVeilBase
}
