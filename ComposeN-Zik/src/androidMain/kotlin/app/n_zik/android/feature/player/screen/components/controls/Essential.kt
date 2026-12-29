@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.feature.player.screen.components.controls

import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch

import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.queueLoopTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.design.glass.material.surfaces.playerControlGlyphColor
import app.n_zik.android.design.glass.material.surfaces.surfaceSourcePalette
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.icons.getUnlikedIcon
import app.n_zik.android.design.icons.nativeControlIndication
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.theme.LocalNativeSurfaceMix
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.toolbar.toolbarInformation
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock as guestLockState
import app.n_zik.android.feature.player.components.artwork.playerTransportGlyph
import app.n_zik.android.feature.player.components.artwork.playerTransportPlate
import app.n_zik.android.feature.player.components.background.LocalPlayerArtworkUnderControls
import app.n_zik.android.feature.player.components.background.rememberPlayerControlBackdrop
import app.n_zik.android.feature.player.components.controls.PlayerTransportIconButton
import app.n_zik.android.feature.player.components.controls.PlayerTransportRibbedSurface
import app.n_zik.android.feature.player.components.controls.PlayerTransportSmallControl
import app.n_zik.android.feature.player.components.controls.playButtonContainerColor
import app.n_zik.android.feature.player.components.controls.playButtonNativeColor
import app.n_zik.android.feature.player.components.controls.playerTransportAction
import app.n_zik.android.feature.player.components.controls.playerTransportFeedback
import app.n_zik.android.feature.player.components.controls.playerTransportIndication
import app.n_zik.android.feature.player.components.controls.playerTransportPlayBackground
import app.n_zik.android.feature.player.components.controls.playerTransportPlayShape
import app.n_zik.android.feature.player.components.controls.playerTransportSurface
import app.n_zik.android.feature.player.components.information.playerFavoriteIcon
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.playback.services.PlayerServiceModern

@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ControlsEssential(
    player: Player,
    binder: PlayerServiceModern.Binder?,
    playbackSpeed: Float,
    shouldBePlaying: Boolean,
    likedAt: Long?,
    playerPlayButtonType: PlayerPlayButtonType,
    isBuffering: Boolean,
    isGradientBackgroundEnabled: Boolean,
    onShowSpeedPlayerDialog: () -> Unit,
    dynamicColorPalette: ColorPalette
) {
    val transportSettings = rememberGlassSettings(GlassScope.PlayerTransport)
    val controlsColor = transportControlColor(dynamicColorPalette)
    val listenTogetherGuestLock by guestLockState
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)
    val previousLabel = stringResource(R.string.player_action_previous)
    val playPauseLabel = stringResource(
        if (shouldBePlaying) R.string.player_notification_pause else R.string.player_action_play,
    )
    val nextLabel = stringResource(R.string.player_action_next)
    val colorPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
    val colorPaletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)
    val isRotated = rememberSaveable(saver = TolerantBoolStateSaver("essential.controls.isRotated")) { mutableStateOf(false) }
    val rotationAngle by animateFloatAsState(
        targetValue = if (isRotated.value) 360F else 0f,
        animationSpec = tween(durationMillis = 200), label = ""
    )
    val actions = transportControlActions(player, binder, shouldBePlaying, isRotated, onShowSpeedPlayerDialog)
    val previousEnabled = actions.previousEnabled
    val nextEnabled = actions.nextEnabled
    val transportPlayShape = playerTransportPlayShape(playerPlayButtonType, rotationAngle)

    var queueLoopType by rememberPreference(queueLoopTypeKey, defaultValue = QueueLoopType.Default)
    val surfaceMix = LocalNativeSurfaceMix.current
    val playContainer = playButtonContainerColor(
        playerPlayButtonType, colorPaletteName, colorPalette(), isGradientBackgroundEnabled, colorPaletteMode,
        blackCoverage = surfaceMix?.transportBlack,
    )
    val nativePlayPlate = essentialPlayPlate(
        playerPlayButtonType, colorPaletteName, colorPaletteMode, playContainer, isGradientBackgroundEnabled,
        surfaceMix?.transportBlack,
    )
    val playColor = essentialPlayColor(
        playerPlayButtonType, colorPaletteName, colorPaletteMode, controlsColor, surfaceMix?.dynamicTransportAccent,
    )
    val previousGlyph = playerTransportGlyph(controlsColor, transportSettings, enabled = previousEnabled)
    val nextGlyph = playerTransportGlyph(controlsColor, transportSettings, enabled = nextEnabled)
    val playPlate = playerTransportPlate(transportSettings, nativePlayPlate,
        hasGlassPlate = playerPlayButtonType != PlayerPlayButtonType.Disabled)
    val (measurePlayGlyph, playBackdrop) = rememberPlayerControlBackdrop(
        transportSettings.enabled || LocalPlayerArtworkUnderControls.current, playPlate,
    )
    val playGlyph = playerControlGlyphColor(playColor, playPlate, measuredBackdrop = playBackdrop)
    val playerBackgroundColors by rememberPreference(playerBackgroundColorsKey,PlayerBackgroundColors.AnimatedGradient)
    val currentMediaItem = player.currentMediaItem

    val likeInteraction = remember { MutableInteractionSource() }
    val repeatInteraction = remember { MutableInteractionSource() }
    val previousInteraction = remember { MutableInteractionSource() }
    val playInteraction = remember { MutableInteractionSource() }
    val nextInteraction = remember { MutableInteractionSource() }

    PlayerTransportSmallControl("like", interactionSource = likeInteraction) {
        val favoritePalette = surfaceSourcePalette()
        PlayerTransportIconButton(
            interactionSource = likeInteraction,
            label = stringResource(R.string.player_action_like),
            color = favoritePalette.favoritesIcon,
            dislikedColor = favoritePalette.red,
            icon = playerFavoriteIcon(likedAt),
            onClick = {
                NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                    currentMediaItem?.let {
                        YouTubeSync.rotateSongLikeState( appContext(), it )
                    }
                }

                actions.rotate()
            },
            modifier = Modifier
                .size(26.dp)
        )
        if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) {
            Icon(
                painter = painterResource(id = getUnlikedIcon()),
                tint = playerTransportGlyph(colorPalette().text, transportSettings),
                contentDescription = null,
                modifier = Modifier
                    .size(26.dp)
            )
        }

    }

    EssentialSkipButton(
        previousGlyph, previousLabel, previousEnabled, previousInteraction,
        R.drawable.play_skip_back, rotationAngle,
    ) { actions.skip(false) }

    Box(
        modifier = Modifier
            .playerTransportAction(playPauseLabel)
            .playerTransportFeedback(playInteraction, transportPlayShape)
            .clip(transportPlayShape).combinedClickable(
                indication = playerTransportIndication(nativeControlIndication()),
                interactionSource = playInteraction,
                onClick = actions.togglePlayback,
                onLongClick = actions.showSpeedDialog,
            )

            .clip(transportPlayShape)
            .playerTransportPlayBackground(
                type = playerPlayButtonType,
                original = playContainer,
            )
            .width(playerPlayButtonType.width.dp)
            .height(playerPlayButtonType.height.dp)

    ) {

        if (playerPlayButtonType == PlayerPlayButtonType.CircularRibbed &&
            !PlayerTransportRibbedSurface(
                filmColor = nativePlayPlate,
                modifier = Modifier.fillMaxSize().rotate(rotationAngle),
            ))
            Image(
                painter = painterResource(R.drawable.a13shape),
                colorFilter = ColorFilter.tint(nativePlayPlate),
                modifier = Modifier
                    .fillMaxSize()
                    .rotate(rotationAngle)
                    ,
                contentDescription = null,
                contentScale = ContentScale.Fit
            )

        TransportPlayGlyph(
            isBuffering, shouldBePlaying, playPlate, playBackdrop, measurePlayGlyph,
            size = if (playerPlayButtonType == PlayerPlayButtonType.Disabled) 40.dp else 30.dp,
            rotationAngle = { rotationAngle },
        ) {
            playGlyph
        }

        TransportSpeedLabel(playbackSpeed, playPlate, playerPlayButtonType)
    }

    EssentialSkipButton(
        nextGlyph, nextLabel, nextEnabled, nextInteraction, R.drawable.play_skip_forward, rotationAngle,
    ) { actions.skip(true) }

    PlayerTransportSmallControl("repeat", surfaceAlpha = guestLockAlpha, interactionSource = repeatInteraction,
        enabled = !listenTogetherGuestLock) {
        PlayerTransportIconButton(
            interactionSource = repeatInteraction,
            label = stringResource(R.string.player_action_repeat),
            icon = queueLoopType.iconId,
            color = colorPalette().text,
            enabled = !listenTogetherGuestLock,
            onClick = {
                if (!listenTogetherGuestLock) {
                    queueLoopType = queueLoopType.next()
                }
            },
            modifier = Modifier.size(26.dp).alpha(guestLockAlpha)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EssentialSkipButton(
    glyph: Color,
    label: String,
    enabled: Boolean,
    interaction: MutableInteractionSource,
    icon: Int,
    rotationAngle: Float,
    onClick: () -> Unit,
) {
    Image(
        painter = painterResource(icon),
        contentDescription = null,
        colorFilter = ColorFilter.tint(glyph),
        modifier = Modifier
            .playerTransportAction(label)
            .alpha(if (enabled) 1f else 0.38f)
            .playerTransportFeedback(interaction, uiRoundnessShape(), enabled = enabled)
            .clip(uiRoundnessShape()).combinedClickable(
                indication = playerTransportIndication(nativeControlIndication()),
                interactionSource = interaction,
                enabled = enabled,
                onClick = onClick,
                onLongClick = toolbarInformation(label),
                onLongClickLabel = label,
            )
            .rotate(rotationAngle)
            .playerTransportSurface()
            .padding(10.dp)
            .size(26.dp)

    )
}

@Composable
private fun essentialPlayPlate(
    playerPlayButtonType: PlayerPlayButtonType,
    colorPaletteName: ColorPaletteName,
    colorPaletteMode: ColorPaletteMode,
    playContainer: Color,
    isGradientBackgroundEnabled: Boolean,
    blackCoverage: Float?,
): Color = when (playerPlayButtonType) {
    PlayerPlayButtonType.CircularRibbed -> playButtonNativeColor(colorPaletteName,
        if (isGradientBackgroundEnabled) colorPalette().background1 else colorPalette().background2,
        colorPaletteMode, blackCoverage = blackCoverage,
    )
    else -> playContainer
}

@Composable
private fun essentialPlayColor(
    playerPlayButtonType: PlayerPlayButtonType,
    colorPaletteName: ColorPaletteName,
    colorPaletteMode: ColorPaletteMode,
    controlsColor: Color,
    accent: Float?,
): Color {
    val dynamicBlackAccent = accent ?: if (colorPaletteName == ColorPaletteName.Dynamic &&
        (colorPaletteMode == ColorPaletteMode.PitchBlack || colorPaletteMode == ColorPaletteMode.PureBlack)) 1f else 0f
    return if (playerPlayButtonType == PlayerPlayButtonType.Disabled) colorPalette().accent
        else lerp(controlsColor, colorPalette().accent, dynamicBlackAccent)
}
