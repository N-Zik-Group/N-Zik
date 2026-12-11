package app.n_zik.android.ui.screens.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.Player

import app.n_zik.android.components.player.M3ECoverColors
import app.n_zik.android.components.player.PlayerCoverIdentity
import app.n_zik.android.components.player.PlayerM3EOccurrences
import app.n_zik.android.components.player.m3eDarkenBy
import app.n_zik.android.components.player.m3eSaturate
import app.n_zik.android.components.player.rememberArtworkDisplayResult
import app.n_zik.android.components.player.rememberPlayerCoverIdentity
import app.n_zik.android.components.theme.LocalPaletteFadeTarget
import app.n_zik.android.components.theme.dynamicArtworkFallback
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.enums.ColorPaletteMode
import app.n_zik.android.enums.ColorPaletteName
import app.n_zik.android.ui.styling.ColorPalette
import app.n_zik.android.ui.styling.applyPitchBlack
import app.n_zik.android.utils.colorPaletteNameKey
import app.n_zik.android.utils.rememberPreference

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
    if (visiblePlayerArtwork) ImageCacheFactory.ObserveDisplayedArtwork()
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
    val presentedCover = remember(player, playerUpdateTrigger, isLandscape) { mutableStateOf<PlayerCoverIdentity?>(null) }
    var presentedCoverOccurrence by remember(m3eOccurrences, isLandscape) { mutableStateOf<Long?>(null) }
    fun onCoverSettled(occurrence: Long, identity: PlayerCoverIdentity) {
        if (occurrence != m3eOccurrences.current || identity != targetCover) return
        presentedCover.value = identity
        presentedCoverOccurrence = occurrence
    }
    val waitingForCover = expectsForegroundCover && paletteCover.artworkUri.isNotBlank() &&
        paletteCover.artworkUri != "null" && (presentedCover.value != paletteCover ||
            (!fullscreenPagerOwnsArtwork && presentedCoverOccurrence != coverOccurrence))
    val dynamicColorPalette = coverDisplay?.palette?.let { palette ->
        if (coverDisplay.forceDark) palette.copy(accent = coverDisplay.foreground ?: palette.text) else palette
    } ?: if (useArtworkTheme) artworkFallback else globalTargetPalette
    val holdBackgroundArtwork = waitingForCover || (visiblePlayerArtwork && !coverDisplayResult.resolved)
    val nextBackgroundArtwork = PlayerBackgroundArtwork(paletteCover.mediaId, paletteCover.artworkUri,
        paletteCover.sourceRevision, coverDisplay, dynamicColorPalette)
    val retainedBackgroundArtwork = remember(playerUpdateTrigger) { mutableStateOf(nextBackgroundArtwork) }
    val backgroundArtwork = if (holdBackgroundArtwork) retainedBackgroundArtwork.value else nextBackgroundArtwork
    if (!holdBackgroundArtwork) SideEffect { retainedBackgroundArtwork.value = nextBackgroundArtwork }

    val backgroundDisplay = backgroundArtwork.display
    val backgroundPalette = backgroundArtwork.palette
    val artworkThemePalette = if (useArtworkTheme) remember(backgroundDisplay?.palette, artworkFallback, colorPaletteMode) {
        val palette = backgroundDisplay?.palette ?: artworkFallback
        when (colorPaletteMode) {
            ColorPaletteMode.PitchBlack, ColorPaletteMode.PureBlack -> palette.applyPitchBlack
            else -> palette
        }
    } else null
    val targetPalette = artworkThemePalette ?: globalTargetPalette
    val coverColors = backgroundDisplay?.colors
    val coverSwatches = coverColors ?: backgroundPalette.accent.toArgb().let { accent ->
        M3ECoverColors(accent, accent, accent, accent, accent, accent, accent)
    }
    val coverBackground = if (coverColors != null || backgroundDisplay?.forceDark == true)
        backgroundDisplay?.background ?: backgroundPalette.background1 else backgroundPalette.background1

    return PreparedPlayerArtwork(
        targetCover = targetCover,
        coverOccurrence = coverOccurrence,
        waitingForCover = waitingForCover,
        holdBackgroundArtwork = holdBackgroundArtwork,
        backgroundArtwork = backgroundArtwork,
        targetPalette = targetPalette,
        coverSwatches = coverSwatches,
        coverBackground = coverBackground,
        presentedCover = presentedCover,
        onCoverSettled = ::onCoverSettled,
        lightTheme = lightTheme,
    )
}
