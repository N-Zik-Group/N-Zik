package app.n_zik.android.ui.screens.player.scene

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State

import app.n_zik.android.components.player.layout.rememberPlayerLandscapeArtworkSize
import app.n_zik.android.enums.appearance.AnimatedGradient
import app.n_zik.android.enums.player.BackgroundProgress
import app.n_zik.android.enums.appearance.CarouselSize
import app.n_zik.android.enums.appearance.ColorPaletteMode
import app.n_zik.android.enums.player.PlayerBackgroundColors
import app.n_zik.android.enums.player.PlayerSwipeSensitivity
import app.n_zik.android.enums.player.PlayerType
import app.n_zik.android.enums.appearance.SwipeAnimationNoThumbnail
import app.n_zik.android.enums.appearance.ThumbnailCoverType
import app.n_zik.android.enums.appearance.ThumbnailType
import app.n_zik.android.ui.screens.player.artwork.animatedGradient
import app.n_zik.android.core.settings.VinylSizeKey
import app.n_zik.android.core.settings.albumCoverRotationKey
import app.n_zik.android.core.settings.animatedGradientKey
import app.n_zik.android.core.settings.backgroundProgressKey
import app.n_zik.android.core.settings.blackgradientKey
import app.n_zik.android.core.settings.bottomgradientKey
import app.n_zik.android.core.settings.carouselKey
import app.n_zik.android.core.settings.carouselSizeKey
import app.n_zik.android.core.settings.clickOnLyricsTextKey
import app.n_zik.android.core.settings.colorPaletteModeKey
import app.n_zik.android.core.settings.controlsExpandedKey
import app.n_zik.android.core.settings.coverThumbnailAnimationKey
import app.n_zik.android.core.settings.effectRotationKey
import app.n_zik.android.core.settings.fadingedgeKey
import app.n_zik.android.core.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.core.settings.noblurKey
import app.n_zik.android.core.settings.playerBackgroundColorsKey
import app.n_zik.android.core.settings.playerSwipeSensitivityKey
import app.n_zik.android.core.settings.playerTypeKey
import app.n_zik.android.core.settings.queueDurationExpandedKey
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.showCoverThumbnailAnimationKey
import app.n_zik.android.core.settings.showTotalTimeQueueKey
import app.n_zik.android.core.settings.showlyricsthumbnailKey
import app.n_zik.android.core.settings.showthumbnailKey
import app.n_zik.android.core.settings.showvisthumbnailKey
import app.n_zik.android.core.settings.swipeAnimationsNoThumbnailKey
import app.n_zik.android.core.settings.textoutlineKey
import app.n_zik.android.core.settings.thumbnailFadeExKey
import app.n_zik.android.core.settings.thumbnailFadeKey
import app.n_zik.android.core.settings.thumbnailSizeDpKey
import app.n_zik.android.core.settings.thumbnailSpacingKey
import app.n_zik.android.core.settings.thumbnailSpacingLKey
import app.n_zik.android.core.settings.thumbnailTapEnabledKey
import app.n_zik.android.core.settings.thumbnailTypeKey
import app.n_zik.android.core.settings.timelineExpandedKey
import app.n_zik.android.core.settings.titleExpandedKey
import app.n_zik.android.core.settings.topPaddingKey

internal class PlayerArtworkPreferences(
    val showlyricsthumbnailState: State<Boolean>,
    val effectRotationEnabledState: State<Boolean>,
    val thumbnailSizeDpState: State<Float>,
    val thumbnailSizeLDpState: State<Float>,
    val showvisthumbnailState: State<Boolean>,
    val thumbnailSpacingState: MutableState<Float>,
    val thumbnailSpacingLState: MutableState<Float>,
    val thumbnailFadeState: MutableState<Float>,
    val thumbnailFadeExState: MutableState<Float>,
    val imageCoverSizeState: MutableState<Float>,
    val showthumbnailState: MutableState<Boolean>,
    val backgroundProgressState: State<BackgroundProgress>,
    val playerTypeState: State<PlayerType>,
    val noblurState: State<Boolean>,
    val fadingedgeState: State<Boolean>,
    val colorPaletteModeState: State<ColorPaletteMode>,
    val playerBackgroundColorsState: State<PlayerBackgroundColors>,
    val animatedGradientState: State<AnimatedGradient>,
    val m3eAlwaysShowShapesState: State<Boolean>,
    val thumbnailTapEnabledState: State<Boolean>,
    val blackgradientState: State<Boolean>,
    val bottomgradientState: State<Boolean>,
    val showCoverThumbnailAnimationState: State<Boolean>,
    val coverThumbnailAnimationState: State<ThumbnailCoverType>,
    val albumCoverRotationState: State<Boolean>,
    val carouselState: State<Boolean>,
    val carouselSizeState: State<CarouselSize>,
    val clickLyricsTextState: State<Boolean>,
    val thumbnailTypeState: State<ThumbnailType>,
    val swipeAnimationNoThumbnailState: State<SwipeAnimationNoThumbnail>,
    val playerSwipeSensitivityState: State<PlayerSwipeSensitivity>,
) {
    val lyricsShownOnCover: Boolean get() = showthumbnailState.value && showlyricsthumbnailState.value
}

@Composable
internal fun rememberPlayerArtworkPreferences(

): PlayerArtworkPreferences {
    val showlyricsthumbnail = rememberPreference(showlyricsthumbnailKey, true)
    val effectRotationEnabled = rememberPreference(effectRotationKey, false)
    val thumbnailSizeDp = rememberPreference(thumbnailSizeDpKey, 90f)
    val thumbnailSizeLDp = rememberPlayerLandscapeArtworkSize()
    val showvisthumbnail = rememberPreference(showvisthumbnailKey, true)
    val thumbnailSpacing = rememberPreference(thumbnailSpacingKey, 0f)
    val thumbnailSpacingL = rememberPreference(thumbnailSpacingLKey, 0f)
    val thumbnailFade = rememberPreference(thumbnailFadeKey, 5f)
    val thumbnailFadeEx = rememberPreference(thumbnailFadeExKey, 5f)
    val imageCoverSize = rememberPreference(VinylSizeKey, 50f)
    val showthumbnail = rememberPreference(showthumbnailKey, true)
    val backgroundProgress = rememberPreference(backgroundProgressKey, BackgroundProgress.MiniPlayer)
    val playerType = rememberPreference(playerTypeKey, PlayerType.Essential)
    val noblur = rememberPreference(noblurKey, true)
    val fadingedge = rememberPreference(fadingedgeKey, false)
    val colorPaletteMode = rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)
    val playerBackgroundColors = rememberPreference(playerBackgroundColorsKey, PlayerBackgroundColors.AnimatedGradient)
    val animatedGradient = rememberPreference(animatedGradientKey, AnimatedGradient.M3EMorphingCover)
    val m3eAlwaysShowShapes = rememberPreference(m3eAlwaysShowShapesKey, false)
    val thumbnailTapEnabled = rememberPreference(thumbnailTapEnabledKey, true)
    val blackgradient = rememberPreference(blackgradientKey, false)
    val bottomgradient = rememberPreference(bottomgradientKey, false)
    val showCoverThumbnailAnimation = rememberPreference(showCoverThumbnailAnimationKey, false)
    val coverThumbnailAnimation = rememberPreference(coverThumbnailAnimationKey, ThumbnailCoverType.Vinyl)
    val albumCoverRotation = rememberPreference(albumCoverRotationKey, false)
    val carousel = rememberPreference(carouselKey, true)
    val carouselSize = rememberPreference(carouselSizeKey, CarouselSize.Biggest)
    val clickLyricsText = rememberPreference(clickOnLyricsTextKey, true)
    val thumbnailType = rememberPreference(thumbnailTypeKey, ThumbnailType.Modern)
    val swipeAnimationNoThumbnail = rememberPreference(swipeAnimationsNoThumbnailKey, SwipeAnimationNoThumbnail.Sliding)
    val playerSwipeSensitivity = rememberPreference(playerSwipeSensitivityKey, PlayerSwipeSensitivity.Medium)

    return PlayerArtworkPreferences(
        showlyricsthumbnailState = showlyricsthumbnail,
        effectRotationEnabledState = effectRotationEnabled,
        thumbnailSizeDpState = thumbnailSizeDp,
        thumbnailSizeLDpState = thumbnailSizeLDp,
        showvisthumbnailState = showvisthumbnail,
        thumbnailSpacingState = thumbnailSpacing,
        thumbnailSpacingLState = thumbnailSpacingL,
        thumbnailFadeState = thumbnailFade,
        thumbnailFadeExState = thumbnailFadeEx,
        imageCoverSizeState = imageCoverSize,
        showthumbnailState = showthumbnail,
        backgroundProgressState = backgroundProgress,
        playerTypeState = playerType,
        noblurState = noblur,
        fadingedgeState = fadingedge,
        colorPaletteModeState = colorPaletteMode,
        playerBackgroundColorsState = playerBackgroundColors,
        animatedGradientState = animatedGradient,
        m3eAlwaysShowShapesState = m3eAlwaysShowShapes,
        thumbnailTapEnabledState = thumbnailTapEnabled,
        blackgradientState = blackgradient,
        bottomgradientState = bottomgradient,
        showCoverThumbnailAnimationState = showCoverThumbnailAnimation,
        coverThumbnailAnimationState = coverThumbnailAnimation,
        albumCoverRotationState = albumCoverRotation,
        carouselState = carousel,
        carouselSizeState = carouselSize,
        clickLyricsTextState = clickLyricsText,
        thumbnailTypeState = thumbnailType,
        swipeAnimationNoThumbnailState = swipeAnimationNoThumbnail,
        playerSwipeSensitivityState = playerSwipeSensitivity,
    )
}

internal class PlayerInformationPreferences(
    val queueDurationExpandedState: State<Boolean>,
    val showTotalTimeQueueState: State<Boolean>,
    val titleExpandedState: State<Boolean>,
    val timelineExpandedState: State<Boolean>,
    val controlsExpandedState: State<Boolean>,
    val textoutlineState: State<Boolean>,
    val topPaddingState: State<Boolean>,
)

@Composable
internal fun rememberPlayerInformationPreferences(

): PlayerInformationPreferences {
    val queueDurationExpanded = rememberPreference(queueDurationExpandedKey, true)
    val showTotalTimeQueue = rememberPreference(showTotalTimeQueueKey, true)
    val titleExpanded = rememberPreference(titleExpandedKey, true)
    val timelineExpanded = rememberPreference(timelineExpandedKey, true)
    val controlsExpanded = rememberPreference(controlsExpandedKey, true)
    val textoutline = rememberPreference(textoutlineKey, false)
    val topPadding = rememberPreference(topPaddingKey, true)

    return PlayerInformationPreferences(
        queueDurationExpandedState = queueDurationExpanded,
        showTotalTimeQueueState = showTotalTimeQueue,
        titleExpandedState = titleExpanded,
        timelineExpandedState = timelineExpanded,
        controlsExpandedState = controlsExpanded,
        textoutlineState = textoutline,
        topPaddingState = topPadding,
    )
}
