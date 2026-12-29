package app.n_zik.android.feature.player.screen.artwork

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.Player

import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.applyPitchBlack
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.theme.LocalPaletteFadeTarget
import app.n_zik.android.design.theme.dynamicArtworkFallback
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.player.components.artwork.M3ECoverColors
import app.n_zik.android.feature.player.components.artwork.PlayerCoverIdentity
import app.n_zik.android.feature.player.components.artwork.m3eDarkenBy
import app.n_zik.android.feature.player.components.artwork.m3eSaturate
import app.n_zik.android.feature.player.components.artwork.rememberArtworkDisplayResult
import app.n_zik.android.feature.player.components.artwork.rememberPlayerCoverIdentity
import app.n_zik.android.feature.player.components.background.PlayerArtworkPaint
import app.n_zik.android.feature.player.components.background.PlayerM3EOccurrences
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.components.artwork.ArtworkDisplayColors

internal class PreparedPlayerArtwork(
    val targetCover: PlayerCoverIdentity,
    val coverOccurrence: Long,
    val waitingForCover: Boolean,
    val holdBackgroundArtwork: Boolean,
    val backgroundArtwork: PlayerBackgroundArtwork,
    val targetPalette: ColorPalette,
    val coverSwatches: M3ECoverColors,
    val coverBackground: Color,
    val presentedCover: MutableState<PlayerCoverIdentity?>,
    val onCoverSettled: (Long, PlayerCoverIdentity) -> Unit,
    private val lightTheme: Boolean,
) {
    fun coverGradientColor(swatch: Int): Color =
        if (backgroundArtwork.display?.forceDark == true || backgroundArtwork.display?.isExtremeBlack == true) coverBackground
        else m3eSaturate(swatch, lightTheme).m3eDarkenBy(lightTheme)
}

internal fun PlayerBackgroundArtwork.playerCoverSwatches(): M3ECoverColors =
    display?.colors ?: palette.accent.toArgb().let { accent ->
        M3ECoverColors(accent, accent, accent, accent, accent, accent, accent)
    }

internal fun PlayerBackgroundArtwork.playerCoverBackground(): Color {
    val artwork = display ?: return palette.background1
    if (artwork.colors == null && !artwork.forceDark) return palette.background1
    return artwork.background ?: palette.background1
}

@Composable
internal fun rememberPlayerArtworkBackground(
    player: Player,
    playerUpdateTrigger: Int,
    isLandscape: Boolean,
    mediaId: String,
    mediaCoverUrl: String,
    colorArtworkId: String,
    colorArtworkUrl: String?,
    fullscreenPagerOwnsArtwork: Boolean,
    visiblePlayerArtwork: Boolean,
    expectsForegroundCover: Boolean,
    lightTheme: Boolean,
    color: ColorPalette,
    colorPaletteMode: ColorPaletteMode,
    m3eOccurrences: PlayerM3EOccurrences,
): PreparedPlayerArtwork {
    val visibility = MediaVisibility.current
    if (visiblePlayerArtwork && !visibility.hidden) ImageCacheFactory.ObserveDisplayedArtwork()
    val coverDisplayResult = rememberArtworkDisplayResult(
        colorArtworkUrl, !lightTheme, awaitArtworkMetadata = colorArtworkId == mediaId,
    )
    val coverDisplay = coverDisplayResult.colors
    val globalTargetPalette = LocalPaletteFadeTarget.current?.colorPalette ?: color
    val paletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
    val useArtworkTheme = paletteName == ColorPaletteName.Dynamic
    val artworkFallback = remember(lightTheme) { dynamicArtworkFallback(!lightTheme) }
    val targetCover = rememberPlayerCoverIdentity(mediaId, mediaCoverUrl)
    val coverOccurrence = m3eOccurrences.current
    val paletteCover = if (colorArtworkId == mediaId) targetCover
        else rememberPlayerCoverIdentity(colorArtworkId, colorArtworkUrl.orEmpty())
    val presentedCover = remember(player, playerUpdateTrigger, isLandscape, visibility) {
        mutableStateOf<PlayerCoverIdentity?>(null)
    }
    val presentedCoverOccurrence = remember(m3eOccurrences, isLandscape, visibility) { mutableStateOf<Long?>(null) }
    val waitingForCover = paletteCover.waitingForFrame(
        expectsForegroundCover, presentedCover, fullscreenPagerOwnsArtwork, presentedCoverOccurrence, coverOccurrence,
    )
    val dynamicColorPalette = artworkTargetPalette(
        coverDisplay, useArtworkTheme, artworkFallback, globalTargetPalette,
    )
    val holdBackgroundArtwork = waitingForCover || (visiblePlayerArtwork && !coverDisplayResult.resolved)
    val nextBackgroundArtwork = PlayerBackgroundArtwork(paletteCover.mediaId, paletteCover.artworkUri,
        paletteCover.sourceRevision, coverDisplay, dynamicColorPalette)
    val retainedBackgroundArtwork = remember(playerUpdateTrigger, visibility) { mutableStateOf(nextBackgroundArtwork) }
    val backgroundArtwork = if (holdBackgroundArtwork) retainedBackgroundArtwork.value else nextBackgroundArtwork
    if (!holdBackgroundArtwork) SideEffect { retainedBackgroundArtwork.value = nextBackgroundArtwork }

    val targetPalette = rememberArtworkTheme(
        useArtworkTheme, backgroundArtwork, artworkFallback, colorPaletteMode, globalTargetPalette,
    )
    return PreparedPlayerArtwork(
        targetCover = targetCover,
        coverOccurrence = coverOccurrence,
        waitingForCover = waitingForCover,
        holdBackgroundArtwork = holdBackgroundArtwork,
        backgroundArtwork = backgroundArtwork,
        targetPalette = targetPalette,
        coverSwatches = backgroundArtwork.playerCoverSwatches(),
        coverBackground = backgroundArtwork.playerCoverBackground(),
        presentedCover = presentedCover,
        onCoverSettled = { occurrence, identity ->
            if (occurrence == m3eOccurrences.current && identity == targetCover) {
                presentedCover.value = identity
                presentedCoverOccurrence.value = occurrence
            }
        },
        lightTheme = lightTheme,
    )
}

@Composable
internal fun Modifier.playerStaticArtworkBackground(
    backgroundMode: PlayerBackgroundColors,
    color: ColorPalette,
    artworkPaint: State<PlayerArtworkPaint>,
    displayedSwatches: State<List<Color>>,
    blackGradient: () -> Boolean,
): Modifier = when (backgroundMode) {
    PlayerBackgroundColors.ColorPalette -> drawBehind {
        val colors = displayedSwatches.value
        val stripeHeight = size.height / 7
        colors.forEachIndexed { index, swatch ->
            drawRect(
                color = swatch,
                topLeft = Offset(0f, index * stripeHeight),
                size = Size(size.width, stripeHeight),
            )
        }
    }
    PlayerBackgroundColors.CoverColor -> drawBehind { drawRect(artworkPaint.value.surface) }
    PlayerBackgroundColors.ThemeColor -> background(color.background1)
    PlayerBackgroundColors.CoverColorGradient, PlayerBackgroundColors.ThemeColorGradient -> {
        val usesCoverGradient = backgroundMode == PlayerBackgroundColors.CoverColorGradient
        val themeStart = surfaceColor(color.background1)
        val themeEnd = surfaceColor(color.background2)
        drawWithCache {
            val cover = if (usesCoverGradient) artworkPaint.value.surface else null
            val brush = Brush.verticalGradient(
                0.5f to (cover ?: themeStart),
                1.0f to if (blackGradient()) Color.Black else cover ?: themeEnd,
                startY = 0.0f,
                endY = 1500.0f,
            )
            onDrawBehind { drawRect(brush) }
        }
    }
    PlayerBackgroundColors.BlurredCoverColor, PlayerBackgroundColors.AnimatedGradient -> this
}

private fun PlayerCoverIdentity.waitingForFrame(
    expectsForegroundCover: Boolean,
    presentedCover: State<PlayerCoverIdentity?>,
    fullscreenPagerOwnsArtwork: Boolean,
    presentedCoverOccurrence: State<Long?>,
    coverOccurrence: Long,
): Boolean = expectsForegroundCover && artworkUri.isNotBlank() && artworkUri != "null" &&
    (presentedCover.value != this || (!fullscreenPagerOwnsArtwork && presentedCoverOccurrence.value != coverOccurrence))

@Composable
private fun rememberArtworkTheme(
    useArtworkTheme: Boolean,
    backgroundArtwork: PlayerBackgroundArtwork,
    artworkFallback: ColorPalette,
    colorPaletteMode: ColorPaletteMode,
    globalTargetPalette: ColorPalette,
): ColorPalette {
    val backgroundDisplay = backgroundArtwork.display
    val artworkThemePalette = if (useArtworkTheme) remember(backgroundDisplay?.palette, artworkFallback, colorPaletteMode) {
        val palette = backgroundDisplay?.palette ?: artworkFallback
        when (colorPaletteMode) {
            ColorPaletteMode.PitchBlack, ColorPaletteMode.PureBlack -> palette.applyPitchBlack
            else -> palette
        }
    } else null
    return artworkThemePalette ?: globalTargetPalette
}

private fun artworkTargetPalette(
    coverDisplay: ArtworkDisplayColors?,
    useArtworkTheme: Boolean,
    artworkFallback: ColorPalette,
    globalTargetPalette: ColorPalette,
): ColorPalette {
    return coverDisplay?.palette?.let { palette ->
        if (coverDisplay.forceDark) palette.copy(accent = coverDisplay.foreground ?: palette.text) else palette
    } ?: if (useArtworkTheme) artworkFallback else globalTargetPalette
}
