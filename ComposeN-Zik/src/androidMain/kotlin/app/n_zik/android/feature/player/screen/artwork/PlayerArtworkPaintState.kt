package app.n_zik.android.feature.player.screen.artwork

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.design.glass.artwork.GlassArtworkTint
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.theme.options.AnimatedGradient
import app.n_zik.android.feature.player.components.artwork.LocalPlayerArtworkPaint
import app.n_zik.android.feature.player.components.artwork.LocalPlayerArtworkPaintTarget
import app.n_zik.android.feature.player.components.artwork.LocalPlayerContrastTarget
import app.n_zik.android.feature.player.components.artwork.PlayerCoverIdentity
import app.n_zik.android.feature.player.components.background.PlayerArtworkPaint
import app.n_zik.android.feature.player.components.background.PlayerFluidColors
import app.n_zik.android.feature.player.components.background.PlayerGradientFade
import app.n_zik.android.feature.player.components.background.PlayerM3EOccurrences
import app.n_zik.android.feature.player.components.background.rememberPlayerGradientFade
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.screen.components.video.PlayerMusicVideo
import app.n_zik.android.feature.player.screen.scene.PlayerArtworkPreferences
import app.n_zik.android.feature.player.screen.scene.PlayerSceneEnvironment

internal class PlayerArtworkPaintState(
    val gradientType: AnimatedGradient,
    val usesAnimatedBackground: Boolean,
    val gradientFade: PlayerGradientFade,
    val gradientSettled: Boolean,
    val usesCoverFluidGradient: Boolean,
    val targetFluidColors: PlayerFluidColors?,
    val targetSwatches: List<Color>?,
    val backdropOwnsPresentation: Boolean,
    val paletteReady: Boolean,
    val artworkPaint: State<PlayerArtworkPaint>,
    val displayedSwatches: State<List<Color>>,
    val artworkAccent: State<Color>,
    val artworkGlass: State<GlassArtworkTint>,
    val backdropSettled: Boolean,
    val hasOpaqueFlatFill: Boolean,
    val sampledTheme: ColorPalette?,
    val sampledCoverBackground: Color?,
)

@UnstableApi
@Composable
internal fun rememberPlayerArtworkPaint(
    mediaItem: MediaItem,
    color: ColorPalette,
    artworkPreferences: PlayerArtworkPreferences,
    routing: PlayerArtworkRouting,
    preparedArtwork: PreparedPlayerArtwork,
    scene: PlayerSceneEnvironment,
    m3eOccurrences: PlayerM3EOccurrences,
    videoSession: PlayerMusicVideo?,
): PlayerArtworkPaintState {
    val playerBackgroundColors by artworkPreferences.playerBackgroundColorsState
    val animatedGradient by artworkPreferences.animatedGradientState
    val coverOccurrence = preparedArtwork.coverOccurrence
    val backgroundArtwork = preparedArtwork.backgroundArtwork
    val backgroundDisplay = backgroundArtwork.display
    val targetPalette = preparedArtwork.targetPalette
    val coverBackground = preparedArtwork.coverBackground
    val decorationsActive = scene.decorationsActive
    val waitForBlurredCover = scene.waitForBlurredCover

    val usesFlatCoverBackground =
        playerBackgroundColors == PlayerBackgroundColors.CoverColor ||
        playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient
    val requestedGradient = remember(animatedGradient, mediaItem.mediaId) {
        if (animatedGradient == AnimatedGradient.Random) AnimatedGradient.entries[(2..13).random()]
        else animatedGradient
    }
    val usesAnimatedBackground = playerBackgroundColors == PlayerBackgroundColors.AnimatedGradient
    val gradientType = rememberDisplayedGradient(animatedGradient, requestedGradient, m3eOccurrences, coverOccurrence)
    val tracksM3EPresentation = usesAnimatedBackground && tracksPresentation(animatedGradient, gradientType)
    val gradientFade = rememberPlayerGradientFade(gradientType, decorationsActive && usesAnimatedBackground)
    val gradientSettled = !usesAnimatedBackground ||
        (gradientFade.target == gradientType && gradientFade.outgoing == null)
    val usesCoverFluidGradient = usesAnimatedBackground &&
        (gradientType == AnimatedGradient.FluidCoverColorGradient || gradientType == AnimatedGradient.M3EMorphingCover)
    val targetFluidColors = preparedArtwork.fluidColors(usesAnimatedBackground)
    val targetSwatches = preparedArtwork.targetSwatches(playerBackgroundColors, usesAnimatedBackground)
    val targetArtworkPaint = preparedArtwork.targetPaint(targetFluidColors, targetSwatches)
    val backdropOwnsPresentation = routing.visiblePlayerArtwork && waitForBlurredCover && !routing.expectsForegroundCover
    val paletteReady = publishPreparedPaint(
        preparedArtwork, mediaItem, scene, backdropOwnsPresentation, targetArtworkPaint,
        tracksM3EPresentation, m3eOccurrences, requestedGradient,
    )
    val scopedArtworkPaint = LocalPlayerArtworkPaint.current
    val latestArtworkTarget = rememberUpdatedState(targetArtworkPaint)
    val artworkPaint = remember(scopedArtworkPaint) {
        derivedStateOf { scopedArtworkPaint?.value ?: latestArtworkTarget.value }
    }
    val latestTargetSwatches = rememberUpdatedState(targetSwatches)
    val displayedSwatches = remember(artworkPaint) {
        derivedStateOf { (artworkPaint.value.swatches ?: latestTargetSwatches.value).orEmpty() }
    }
    val hasOpaqueFlatFill = hasOpaqueFlatFill(artworkPaint, playerBackgroundColors, color)

    val artworkAccent = remember(artworkPaint) { derivedStateOf { artworkPaint.value.accent } }
    val artworkGlass = remember(artworkPaint) { derivedStateOf { artworkPaint.value.glass } }
    SideEffect { videoSession?.controlArtworkAccent = artworkAccent }
    val backdropSettled = isBackdropSettled(artworkPaint, targetArtworkPaint, usesFlatCoverBackground)
    val sampledTheme = sampledPlayerTheme(
        playerBackgroundColors, usesAnimatedBackground, gradientType, targetPalette, waitForBlurredCover, usesCoverFluidGradient,
    )
    val sampledCoverBackground = if (backgroundDisplay == null) sampledTheme?.background1 else coverBackground

    return PlayerArtworkPaintState(
        gradientType,
        usesAnimatedBackground,
        gradientFade,
        gradientSettled,
        usesCoverFluidGradient,
        targetFluidColors,
        targetSwatches,
        backdropOwnsPresentation,
        paletteReady,
        artworkPaint,
        displayedSwatches,
        artworkAccent,
        artworkGlass,
        backdropSettled,
        hasOpaqueFlatFill,
        sampledTheme,
        sampledCoverBackground,
    )
}

@Composable
private fun rememberDisplayedGradient(
    animatedGradient: AnimatedGradient,
    requestedGradient: AnimatedGradient,
    m3eOccurrences: PlayerM3EOccurrences,
    coverOccurrence: Long,
): AnimatedGradient {
    val randomGradientReady = animatedGradient != AnimatedGradient.Random ||
        m3eOccurrences.isPresented(coverOccurrence, requestedGradient)
    var displayedGradient by remember(animatedGradient) { mutableStateOf(requestedGradient) }
    val gradientType = if (randomGradientReady) requestedGradient else displayedGradient
    if (randomGradientReady) SideEffect { displayedGradient = gradientType }
    return gradientType
}

private fun tracksPresentation(animatedGradient: AnimatedGradient, gradientType: AnimatedGradient): Boolean =
    animatedGradient == AnimatedGradient.Random ||
        gradientType == AnimatedGradient.M3EMorphingTheme || gradientType == AnimatedGradient.M3EMorphingCover

private fun PreparedPlayerArtwork.fluidColors(usesAnimatedBackground: Boolean): PlayerFluidColors? {
    val backgroundDisplay = backgroundArtwork.display
    val backgroundPalette = backgroundArtwork.palette
    // Outgoing renderers still need their paint roles while the next effect fades in.
    return when {
        !usesAnimatedBackground -> null
        backgroundDisplay?.isExtremeBlack == true -> PlayerFluidColors.ExtremeBlackCover
        else -> PlayerFluidColors(backgroundPalette.background0, backgroundPalette.background2, backgroundPalette.background1, coverBackground)
    }
}

private fun PreparedPlayerArtwork.targetSwatches(
    playerBackgroundColors: PlayerBackgroundColors,
    usesAnimatedBackground: Boolean,
): List<Color>? {
    if (playerBackgroundColors != PlayerBackgroundColors.ColorPalette && !usesAnimatedBackground) return null
    val (dominant, vibrant, lightVibrant, darkVibrant, muted, lightMuted, darkMuted) = coverSwatches
    return if (usesAnimatedBackground) {
        listOf(dominant, vibrant, lightVibrant, darkVibrant, muted, lightMuted, darkMuted).map(this::coverGradientColor)
    } else {
        listOf(Color(dominant), Color(vibrant), Color(lightVibrant), Color(darkVibrant),
            Color(muted), Color(lightMuted), Color(darkMuted))
    }
}

private fun PreparedPlayerArtwork.targetPaint(
    targetFluidColors: PlayerFluidColors?,
    targetSwatches: List<Color>?,
): PlayerArtworkPaint {
    val backgroundDisplay = backgroundArtwork.display
    val backgroundPalette = backgroundArtwork.palette
    val coverForeground = backgroundDisplay?.takeIf { it.colors != null || it.forceDark }?.foreground
    return PlayerArtworkPaint(
        backgroundPalette.accent, coverBackground, targetFluidColors, targetSwatches,
        GlassArtworkTint(backgroundDisplay?.dominant, if (backgroundDisplay?.forceDark == true) 1f else 0f),
        lyricsForeground = coverForeground ?: Color.DarkGray,
        visualizerForeground = coverForeground ?: Color.White,
        lyricsSurface = backgroundDisplay?.takeIf { it.forceDark }?.background ?: targetPalette.accent,
        themePalette = targetPalette,
    )
}

@Composable
private fun hasOpaqueFlatFill(
    artworkPaint: State<PlayerArtworkPaint>,
    playerBackgroundColors: PlayerBackgroundColors,
    color: ColorPalette,
): Boolean {
    val opaqueCoverFill by remember(artworkPaint) {
        derivedStateOf { artworkPaint.value.surface.alpha == 1f }
    }
    return when (playerBackgroundColors) {
        PlayerBackgroundColors.CoverColor -> opaqueCoverFill
        PlayerBackgroundColors.ThemeColor -> color.background1.alpha == 1f
        else -> false
    }
}

@Composable
private fun isBackdropSettled(
    artworkPaint: State<PlayerArtworkPaint>,
    targetArtworkPaint: PlayerArtworkPaint,
    usesFlatCoverBackground: Boolean,
): Boolean = remember(artworkPaint, targetArtworkPaint, usesFlatCoverBackground) {
    derivedStateOf {
        val displayed = artworkPaint.value
        (!usesFlatCoverBackground || displayed.surface == targetArtworkPaint.surface) &&
            displayed.fluid == targetArtworkPaint.fluid && displayed.swatches == targetArtworkPaint.swatches
    }
}.value

private fun sampledPlayerTheme(
    playerBackgroundColors: PlayerBackgroundColors,
    usesAnimatedBackground: Boolean,
    gradientType: AnimatedGradient,
    targetPalette: ColorPalette,
    waitForBlurredCover: Boolean,
    usesCoverFluidGradient: Boolean,
): ColorPalette? {
    val usesArtworkSwatches = playerBackgroundColors == PlayerBackgroundColors.ColorPalette ||
        (usesAnimatedBackground && (gradientType == AnimatedGradient.Linear || gradientType == AnimatedGradient.Mesh))
    return targetPalette.takeUnless { waitForBlurredCover || usesCoverFluidGradient || usesArtworkSwatches }
}

@UnstableApi
@Composable
private fun publishPreparedPaint(
    preparedArtwork: PreparedPlayerArtwork,
    mediaItem: MediaItem,
    scene: PlayerSceneEnvironment,
    backdropOwnsPresentation: Boolean,
    targetArtworkPaint: PlayerArtworkPaint,
    tracksM3EPresentation: Boolean,
    m3eOccurrences: PlayerM3EOccurrences,
    requestedGradient: AnimatedGradient,
): Boolean {
    val coverOccurrence = preparedArtwork.coverOccurrence
    val holdBackgroundArtwork = preparedArtwork.holdBackgroundArtwork
    val backgroundArtwork = preparedArtwork.backgroundArtwork
    val decorationsVisible = scene.decorationsVisible
    val presentedBackdrop by scene.presentedBackdropState
    val artworkPaintTarget = LocalPlayerArtworkPaintTarget.current
    val contrastTarget = LocalPlayerContrastTarget.current
    val backdropPresented = presentedBackdrop == PlayerCoverIdentity(
        backgroundArtwork.mediaId, backgroundArtwork.coverUrl.orEmpty(), backgroundArtwork.coverRevision,
    )
    val paletteReady = !holdBackgroundArtwork && (!backdropOwnsPresentation || backdropPresented)
    if (paletteReady) {
        SideEffect {
            artworkPaintTarget?.value = targetArtworkPaint
            contrastTarget?.value = backgroundArtwork.coverUrl to backgroundArtwork.coverRevision
            if (tracksM3EPresentation && decorationsVisible && backgroundArtwork.mediaId == mediaItem.mediaId) {
                m3eOccurrences.present(coverOccurrence, requestedGradient)
            }
        }
    }
    return paletteReady
}
