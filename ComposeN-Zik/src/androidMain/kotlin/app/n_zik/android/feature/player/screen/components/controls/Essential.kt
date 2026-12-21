@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.feature.player.screen.components.controls

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.surfaces.TextContrast
import app.n_zik.android.design.glass.material.surfaces.playerControlGlyphColor
import app.n_zik.android.design.glass.material.surfaces.surfaceGlyphColor
import app.n_zik.android.design.glass.material.surfaces.surfaceProgressTrackColor
import app.n_zik.android.design.glass.material.surfaces.surfaceSourcePalette
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.feature.player.components.artwork.LocalCarouselButtonNavigation
import app.n_zik.android.feature.player.components.artwork.monochromeControlsColor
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
import app.n_zik.android.feature.player.components.controls.rememberPlayerSkipAvailability
import app.n_zik.android.feature.player.components.information.playerFavoriteIcon
import app.n_zik.android.design.theme.LocalNativeSurfaceMix
import app.n_zik.android.design.icons.nativeControlIndication
import app.n_zik.android.design.toolbar.toolbarInformation
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerControlsColors
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.handleTransportPrevious
import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.feature.player.components.controls.getUnlikedIcon
import app.n_zik.android.data.settings.jumpPreviousKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerControlsColorsKey
import app.n_zik.android.data.settings.queueLoopTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.ui.semiBold

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ControlsEssential(
    player: Player,
    binder: PlayerServiceModern.Binder?,
    position: () -> Long,
    playbackSpeed: Float,
    shouldBePlaying: Boolean,
    likedAt: Long?,
    mediaId: String,
    playerPlayButtonType: PlayerPlayButtonType,
    isBuffering: Boolean,
    isGradientBackgroundEnabled: Boolean,
    onShowSpeedPlayerDialog: () -> Unit,
    dynamicColorPalette: ColorPalette
) {
    val transportSettings = rememberGlassSettings(GlassScope.PlayerTransport)
    val playerControlsColors by rememberPreference(playerControlsColorsKey, PlayerControlsColors.Monochrome)
    val controlsColor = when (playerControlsColors) {
        PlayerControlsColors.Cover -> dynamicColorPalette.accent
        // Monochrome follows the effective palette tone, not a hardcoded white
        // (spec-achromatic-ramp-luminance-cap)
        PlayerControlsColors.Monochrome -> monochromeControlsColor(surfaceSourcePalette())
        else -> colorPalette().accent
    }
    // Listen Together guest lock (spec-listen-together-guest-lock-hardening): a guest in a
    // room cannot skip, change speed, or repeat; play/pause stays available.

    // Locked controls are non-interactive and visibly disabled.
    val listenTogetherGuestLock by app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)
    val skipAvailability by rememberPlayerSkipAvailability(player)
    val previousEnabled = !listenTogetherGuestLock && skipAvailability.previous
    val nextEnabled = !listenTogetherGuestLock && skipAvailability.next
    val carouselNavigation = LocalCarouselButtonNavigation.current
    val previousLabel = stringResource(R.string.player_action_previous)
    val playPauseLabel = stringResource(
        if (shouldBePlaying) R.string.player_notification_pause else R.string.player_action_play,
    )
    val nextLabel = stringResource(R.string.player_action_next)
    val context = LocalContext.current
    val colorPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
    val colorPaletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)
    var effectRotationEnabled by rememberPreference(effectRotationKey, false)
    // Issue #881 (gh-881): tolerant saver (spec M5).
    var isRotated by rememberSaveable(saver = TolerantBoolStateSaver("essential.controls.isRotated")) { mutableStateOf(false) }
    val rotationAngle by animateFloatAsState(
        targetValue = if (isRotated) 360F else 0f,
        animationSpec = tween(durationMillis = 200), label = ""
    )
    val transportPlayShape = playerTransportPlayShape(playerPlayButtonType, rotationAngle)
    val shouldBePlayingTransition = updateTransition(shouldBePlaying, label = stringResource(R.string.player_debug_should_be_playing))
    val playPauseRoundness by shouldBePlayingTransition.animateDp(
        transitionSpec = { tween(durationMillis = 100, easing = LinearEasing) },
        label = stringResource(R.string.player_debug_play_pause_roundness),
        targetValueByState = { if (it) 32.dp else 16.dp }
    )

    var queueLoopType by rememberPreference(queueLoopTypeKey, defaultValue = QueueLoopType.Default)
    val surfaceMix = LocalNativeSurfaceMix.current
    val playContainer = playButtonContainerColor(
        playerPlayButtonType, colorPaletteName, colorPalette(), isGradientBackgroundEnabled, colorPaletteMode,
        blackCoverage = surfaceMix?.transportBlack,
    )
    val nativePlayPlate = when (playerPlayButtonType) {
        PlayerPlayButtonType.CircularRibbed -> playButtonNativeColor(colorPaletteName,
            if (isGradientBackgroundEnabled) colorPalette().background1 else colorPalette().background2,
            colorPaletteMode, blackCoverage = surfaceMix?.transportBlack,
        )
        else -> playContainer
    }
    val dynamicBlackAccent = surfaceMix?.dynamicTransportAccent ?: if (colorPaletteName == ColorPaletteName.Dynamic &&
        (colorPaletteMode == ColorPaletteMode.PitchBlack || colorPaletteMode == ColorPaletteMode.PureBlack)) 1f else 0f
    val playColor = if (playerPlayButtonType == PlayerPlayButtonType.Disabled) colorPalette().accent
        else lerp(controlsColor, colorPalette().accent, dynamicBlackAccent)
    val previousGlyph = playerTransportGlyph(controlsColor, transportSettings, enabled = previousEnabled)
    val nextGlyph = playerTransportGlyph(controlsColor, transportSettings, enabled = nextEnabled)
    val playPlate = playerTransportPlate(transportSettings, nativePlayPlate,
        hasGlassPlate = playerPlayButtonType != PlayerPlayButtonType.Disabled)
    val (measurePlayGlyph, playBackdrop) = rememberPlayerControlBackdrop(
        transportSettings.enabled || LocalPlayerArtworkUnderControls.current, playPlate,
    )
    val playGlyph = playerControlGlyphColor(playColor, playPlate, measuredBackdrop = playBackdrop)
    val playerBackgroundColors by rememberPreference(playerBackgroundColorsKey,PlayerBackgroundColors.AnimatedGradient)
    val jumpPrevious by rememberPreference(jumpPreviousKey, "3")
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

                if (effectRotationEnabled) isRotated = !isRotated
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

    Image(
        painter = painterResource(R.drawable.play_skip_back),
        contentDescription = null,
        colorFilter = ColorFilter.tint(previousGlyph),
        modifier = Modifier
            .playerTransportAction(previousLabel)
            .alpha(if (previousEnabled) 1f else 0.38f)
            .playerTransportFeedback(previousInteraction, uiRoundnessShape(), enabled = previousEnabled)
            .clip(uiRoundnessShape()).combinedClickable(
                indication = playerTransportIndication(nativeControlIndication()),
                interactionSource = previousInteraction,
                enabled = previousEnabled,
                onClick = {
                    if (previousEnabled && player.handleTransportPrevious(jumpPrevious, carouselNavigation)) {
                        if (effectRotationEnabled) isRotated = !isRotated
                    }
                },
                onLongClick = toolbarInformation(previousLabel),
                onLongClickLabel = previousLabel,
            )
            .rotate(rotationAngle)
            .playerTransportSurface()
            .padding(10.dp)
            .size(26.dp)

    )



    Box(
        modifier = Modifier
            .playerTransportAction(playPauseLabel)
            .playerTransportFeedback(playInteraction, transportPlayShape)
            .clip(transportPlayShape).combinedClickable(
                indication = playerTransportIndication(nativeControlIndication()),
                interactionSource = playInteraction,
                onClick = {
                    if (shouldBePlaying) {
                        if (binder == null) player.pause() else binder.gracefulPause()
                    } else {
                        if (binder == null) player.play() else binder.gracefulPlay()
                    }
                    if (effectRotationEnabled) isRotated = !isRotated
                },
                // Speed dialog is a playback control: a locked guest gets the shared blocked
                // toast instead of a silent no-op (the play button itself stays available)
                onLongClick = {
                    if (listenTogetherGuestLock) ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
                    else onShowSpeedPlayerDialog()
                }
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

        if (isBuffering && shouldBePlaying) {
            val arc = if (playBackdrop == null) surfaceGlyphColor(colorPalette().accent, playPlate)
                else playerControlGlyphColor(colorPalette().accent, playPlate, measuredBackdrop = playBackdrop)
            val track = if (playBackdrop == null) surfaceGlyphColor(colorPalette().text, playPlate)
                else playerControlGlyphColor(colorPalette().text, playPlate, measuredBackdrop = playBackdrop)
            CircularWavyProgressIndicator(
                color = arc,
                trackColor = surfaceProgressTrackColor(arc, track, playPlate),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(if (playerPlayButtonType == PlayerPlayButtonType.Disabled) 40.dp else 30.dp)
                    .then(measurePlayGlyph),
                stroke = Stroke(width = with(LocalDensity.current) { 4.dp.toPx() }),
                trackStroke = Stroke(width = with(LocalDensity.current) { 4.dp.toPx() })
            )
        } else {
            Image(
                painter = painterResource(if (shouldBePlaying) R.drawable.pause else R.drawable.play),
                contentDescription = null,
                colorFilter = ColorFilter.tint(playGlyph),
                modifier = Modifier
                    .rotate(rotationAngle)
                    .align(Alignment.Center)
                    .size(if (playerPlayButtonType == PlayerPlayButtonType.Disabled) 40.dp else 30.dp)
                    .then(measurePlayGlyph)

            )
        }

        if (playbackSpeed != 1f)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)

            ) {
                BasicText(
                    text = stringResource(R.string.player_playback_speed_value, playbackSpeed),
                    style = TextStyle(
                        color = surfaceGlyphColor(colorPalette().text, playPlate, TextContrast),
                        fontStyle = typography().xxxs.semiBold.fontStyle,
                        fontSize = typography().xxxs.semiBold.fontSize
                    ),
                    maxLines = 1,
                    modifier = Modifier
                        .padding(bottom = if (playerPlayButtonType != PlayerPlayButtonType.CircularRibbed) 5.dp else 15.dp)
                )
            }
    }




    Image(
        painter = painterResource(R.drawable.play_skip_forward),
        contentDescription = null,
        colorFilter = ColorFilter.tint(nextGlyph),
        modifier = Modifier
            .playerTransportAction(nextLabel)
            .alpha(if (nextEnabled) 1f else 0.38f)
            .playerTransportFeedback(nextInteraction, uiRoundnessShape(), enabled = nextEnabled)
            .clip(uiRoundnessShape()).combinedClickable(
                indication = playerTransportIndication(nativeControlIndication()),
                interactionSource = nextInteraction,
                enabled = nextEnabled,
                onClick = {
                    if (nextEnabled) {
                        if ((carouselNavigation?.invoke(true) == true || player.playNextIfAvailable()) && effectRotationEnabled) {
                            isRotated = !isRotated
                        }
                    }
                },
                onLongClick = toolbarInformation(nextLabel),
                onLongClickLabel = nextLabel,
            )
            .rotate(rotationAngle)
            .playerTransportSurface()
            .padding(10.dp)
            .size(26.dp)

    )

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
