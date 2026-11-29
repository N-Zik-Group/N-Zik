@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.ui.screens.player.components.controls

import app.n_zik.android.components.player.PlayerTitleBadges
import app.n_zik.android.components.player.rememberPlayerTitleBadgeTransition
import androidx.media3.common.Player
import app.n_zik.android.components.player.PlayerInformationFavoriteAction
import app.n_zik.android.components.player.playerFavoriteIcon
import app.n_zik.android.components.player.PlayerInformationFavoriteBackdrop
import app.n_zik.android.components.glass.GlassStandaloneActionSize
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.ui.saveable.TolerantBoolStateSaver
import app.n_zik.android.uiRoundnessShape

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.CircularWavyProgressIndicator

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import app.n_zik.android.components.ui.nativeControlIndication
import androidx.compose.material3.ripple
import app.n_zik.android.components.glass.explicitBadgeIconId
import app.n_zik.android.components.glass.glassExplicitBadgeBackground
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.components.ui.toolbarInformation
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.appContext
import app.n_zik.android.cleanPrefix
import app.n_zik.android.colorPalette
import app.n_zik.android.enums.ButtonState
import app.n_zik.android.enums.ColorPaletteMode
import app.n_zik.android.enums.ColorPaletteName
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.enums.PlayerBackgroundColors
import app.n_zik.android.enums.PlayerControlsType
import app.n_zik.android.enums.PlayerPlayButtonType
import app.n_zik.android.enums.QueueLoopType
import app.n_zik.android.models.Info
import app.n_zik.android.models.ui.UiMedia
import app.n_zik.android.listentogether.guestLockedAlpha
import app.n_zik.android.listentogether.ListenTogetherGuestGuardPlayer
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.typography
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.components.dialog.common.SelectorArtistsDialog
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.utils.HorizontalfadingEdge2
import app.n_zik.android.utils.bold
import app.n_zik.android.utils.buttonStateKey
import app.n_zik.android.utils.colorPaletteModeKey
import app.n_zik.android.utils.colorPaletteNameKey
import app.n_zik.android.utils.conditional
import app.n_zik.android.utils.effectRotationKey
import app.n_zik.android.utils.getUnlikedIcon
import app.n_zik.android.utils.jumpPreviousKey
import app.n_zik.android.playback.utils.parsePreviousTrackThreshold
import app.n_zik.android.playback.utils.shouldRestartTrackOnPrevious
import app.n_zik.android.utils.playPrevious
import app.n_zik.android.utils.playerBackgroundColorsKey
import app.n_zik.android.utils.playerControlsTypeKey
import app.n_zik.android.utils.queueLoopTypeKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.semiBold
import app.n_zik.android.utils.showthumbnailKey
import app.n_zik.android.utils.textCopyToClipboard
import app.n_zik.android.utils.textoutlineKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.launch
import app.n_zik.android.core.sync.YouTubeSync
import app.n_zik.android.ui.styling.ColorPalette
import app.n_zik.android.enums.PlayerControlsColors
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import app.n_zik.android.utils.playerControlsColorsKey
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.player.playerTransportAction
import app.n_zik.android.components.player.playerTransportFeedback
import app.n_zik.android.components.player.rememberPlayerSkipAvailability
import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.components.player.LocalCarouselButtonNavigation
import app.n_zik.android.components.player.playerTransportIndication
import app.n_zik.android.components.player.PlayerTransportIconButton
import app.n_zik.android.components.player.PlayerTransportSmallControl
import app.n_zik.android.components.player.PlayerTransportRibbedSurface
import app.n_zik.android.components.player.playerTransportPlayShape
import app.n_zik.android.components.player.playerTransportPlayBackground
import app.n_zik.android.components.player.playerTransportSurface
import app.n_zik.android.components.glass.surfaceSourcePalette
import app.n_zik.android.components.player.monochromeControlsColor
import app.n_zik.android.components.player.LocalPlayerArtworkUnderControls
import app.n_zik.android.components.player.opposingTextOutlineColor
import app.n_zik.android.components.player.playerTrackLabelColor
import app.n_zik.android.components.glass.TextContrast
import app.n_zik.android.components.glass.surfaceGlyphColor
import app.n_zik.android.components.glass.playerControlGlyphColor
import app.n_zik.android.components.player.rememberPlayerControlBackdrop
import app.n_zik.android.components.glass.surfaceProgressTrackColor
import app.n_zik.android.components.player.playerTextOutlineColor
import app.n_zik.android.components.player.playerTransportGlyph
import app.n_zik.android.components.player.playerTransportPlate
import app.n_zik.android.components.player.playButtonNativeColor
import app.n_zik.android.components.theme.LocalNativeSurfaceMix
import androidx.compose.ui.graphics.lerp


@UnstableApi
@ExperimentalFoundationApi
@Composable
fun InfoAlbumAndArtistEssential(
    player: Player,
    navController: NavController,
    albumId: String?,
    media: UiMedia,
    mediaId: String,
    title: String?,
    likedAt: Long?,
    artistIds: List<Info>?,
    artist: String?,
    isExplicit: Boolean,
    onCollapse: () -> Unit,
    disableScrollingText: Boolean = false,
    isRecommended: Boolean = false,
) {
    val glassTextFeedback = rememberGlassSettings().enabled
    val sampleNativeText = !glassTextFeedback && LocalPlayerArtworkUnderControls.current
    val (measureTitle, titleSurface) = rememberPlayerControlBackdrop(sampleNativeText, Color.Transparent, measureText = true)
    val (measureArtist, artistSurface) = rememberPlayerControlBackdrop(sampleNativeText, Color.Transparent, measureText = true)
    val titleColor = playerTrackLabelColor(albumId != null, titleSurface)
    val artistColor = playerTrackLabelColor(artistIds?.isEmpty() != true, artistSurface)

    val playerControlsType by rememberPreference(playerControlsTypeKey, PlayerControlsType.Essential)
    var showthumbnail by rememberPreference(showthumbnailKey, true)
    var selectedArtists by remember(mediaId, artistIds) { mutableStateOf<List<Info>?>(null) }
    var textoutline by rememberPreference(textoutlineKey, false)
    val buttonState by rememberPreference(buttonStateKey, ButtonState.Idle)

    PlayerInformationFavoriteBackdrop(playerControlsType == PlayerControlsType.Modern) { titleBackdrop, favoriteBackdrop ->
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
    ) {

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {


            val badges = rememberPlayerTitleBadgeTransition(isRecommended, isExplicit)
            val badgeOverflow = glassTextFeedback && (badges.currentState.hasBadges || badges.targetState.hasBadges)
            var modifierTitle = Modifier
                .then(if (badgeOverflow) Modifier else Modifier.clip(uiRoundnessShape()))
                .combinedClickable (
                    indication = if (glassTextFeedback) LocalIndication.current else ripple(bounded = true),
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {
                        if (albumId != null) {
                            navController.navigate(route = "${NavRoutes.album.name}/${albumId}")
                            onCollapse()
                        }
                    },
                    onLongClick = {
                        textCopyToClipboard(cleanPrefix(title ?: ""), context = appContext())
                    }
                )

            if (!disableScrollingText && !badgeOverflow) modifierTitle = modifierTitle.basicMarquee()

            /*if (isExplicit || playerControlsType == PlayerControlsType.Modern ) {
                Box(
                    modifier = Modifier.weight(0.1f)
                ) {
                    if (isExplicit) {
                        IconButton(
                            icon = R.drawable.explicit,
                            color = colorPalette().text,
                            enabled = true,
                            onClick = {},
                            modifier = Modifier
                                .size(18.dp)
                                .align(Alignment.Center)
                        )
                    }
                }
            }*/

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .then(if (badgeOverflow) Modifier else titleBackdrop)
                    .conditional(!disableScrollingText && !badgeOverflow){HorizontalfadingEdge2(0.025f)},
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = modifierTitle
                    .conditional(!disableScrollingText) {padding(horizontal = maxWidth * 0.025f)}
                    .conditional(playerControlsType == PlayerControlsType.Modern) { padding(start = GlassStandaloneActionSize) }
                ) {
                    PlayerTitleBadges(badges, 18.dp, gap = 5.dp)
                    // The badge must stay outside the text's clip, marquee and offscreen fade canvas.
                    Box(modifier = (if (badgeOverflow) Modifier
                        .weight(1f, fill = false)
                        .then(titleBackdrop)
                        .clip(uiRoundnessShape())
                        .conditional(!disableScrollingText) { HorizontalfadingEdge2(0.025f).basicMarquee() }
                        else Modifier).then(measureTitle)) {
                        BasicText(
                            text = cleanPrefix(title ?: ""),
                            style = TextStyle(
                                textAlign = TextAlign.Center,
                                color = titleColor,
                                fontStyle = typography().l.bold.fontStyle,
                                fontWeight = typography().l.bold.fontWeight,
                                fontSize = typography().l.bold.fontSize,
                                fontFamily = typography().l.bold.fontFamily
                            ),
                            maxLines = 1,
                        )
                        BasicText(
                            text = cleanPrefix(title ?: ""),
                            style = TextStyle(
                                drawStyle = Stroke(width = 1.5f, join = StrokeJoin.Round),
                                textAlign = TextAlign.Center,
                                color = if (!textoutline) Color.Transparent
                                else if (titleSurface != null) opposingTextOutlineColor(titleColor, 0.5f)
                                else playerTextOutlineColor(colorPalette().isDark, 0.5f),
                                fontStyle = typography().l.bold.fontStyle,
                                fontWeight = typography().l.bold.fontWeight,
                                fontSize = typography().l.bold.fontSize,
                                fontFamily = typography().l.bold.fontFamily
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }

            if (playerControlsType == PlayerControlsType.Modern) {
                val favoritePalette = surfaceSourcePalette()
                PlayerInformationFavoriteAction(
                    ownBackdrop = favoriteBackdrop,
                    color = favoritePalette.favoritesIcon,
                    dislikedColor = favoritePalette.red,
                    icon = playerFavoriteIcon(likedAt),
                    onClick = {
                        player.currentMediaItem?.takeIf { it.mediaId == mediaId }?.let { item ->
                            NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                                YouTubeSync.rotateSongLikeState(appContext(), item)
                            }
                        }
                    },
                )
            }
        }

    }

    }

    Spacer(
        modifier = Modifier
            .height(10.dp)
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
    ) {

        DialogPresence(target = selectedArtists) { artists ->
            SelectorArtistsDialog(
                title = stringResource(R.string.library_artists_title),
                onDismiss = { selectedArtists = null },
                values = artists,
                onValueSelected = {
                    navController.navigate(route = "${NavRoutes.artist.name}/${it}")
                    selectedArtists = null
                    onCollapse()
                }
            )
        }


        var modifierArtist = Modifier
            .clip(uiRoundnessShape()).combinedClickable (
                indication = if (glassTextFeedback) LocalIndication.current else ripple(bounded = true),
                interactionSource = remember { MutableInteractionSource() },
                onClick = {
                    if (artistIds?.isNotEmpty() == true && artistIds.size > 1)
                        selectedArtists = artistIds
                    if (artistIds?.isNotEmpty() == true && artistIds.size == 1) {
                        navController.navigate(route = "${NavRoutes.artist.name}/${artistIds[0].id}")
                        onCollapse()
                    }
                },
                onLongClick = {
                    textCopyToClipboard(artist ?: "", context = appContext())
                }
            )

        if (!disableScrollingText) modifierArtist = modifierArtist.basicMarquee()

        BoxWithConstraints(
            modifier = Modifier
                .conditional(!disableScrollingText){HorizontalfadingEdge2(0.025f)},
            contentAlignment = Alignment.Center
        ) {
            val artistHorizontalInset = maxWidth * .025f
            Box((if (glassTextFeedback) modifierArtist
                .conditional(!disableScrollingText) { padding(horizontal = artistHorizontalInset) } else Modifier)
                .then(measureArtist)) {
            BasicText(
                text = artist ?: "",
                style = TextStyle(
                    textAlign = TextAlign.Center,
                    color = artistColor,
                    fontStyle = typography().m.bold.fontStyle,
                    fontSize = typography().m.bold.fontSize,
                    //fontWeight = typography().m.bold.fontWeight,
                    fontFamily = typography().m.bold.fontFamily
                ),
                maxLines = 1,
                modifier = if (glassTextFeedback) Modifier else modifierArtist
                    .conditional(!disableScrollingText){padding(horizontal = artistHorizontalInset)}

            )
            BasicText(
                text = artist ?: "",
                style = TextStyle(
                    drawStyle = Stroke(width = 1.5f, join = StrokeJoin.Round),
                    textAlign = TextAlign.Center,
                    color = if (!textoutline) Color.Transparent
                    else if (artistSurface != null) opposingTextOutlineColor(artistColor, 0.5f)
                    else playerTextOutlineColor(colorPalette().isDark, 0.5f),
                    fontStyle = typography().m.bold.fontStyle,
                    fontSize = typography().m.bold.fontSize,
                    //fontWeight = typography().m.bold.fontWeight,
                    fontFamily = typography().m.bold.fontFamily
                ),
                maxLines = 1,
                modifier = if (glassTextFeedback) Modifier else modifierArtist
                    .conditional(!disableScrollingText){padding(horizontal = artistHorizontalInset)}

            )
            }
        }

    }

}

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
    val listenTogetherGuestLock by app.n_zik.android.listentogether.listenTogetherGuestLock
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
    val playContainer = app.n_zik.android.components.player.playButtonContainerColor(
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
                    if (previousEnabled) {
                        val threshold = parsePreviousTrackThreshold(jumpPrevious) ?: 0
                        if (shouldRestartTrackOnPrevious(player.hasPreviousMediaItem(), player.currentPosition, threshold)) {
                            player.seekTo(0)
                        }
                        else if (carouselNavigation?.invoke(false) != true) player.playPrevious()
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
                    Toaster.s(queueLoopType.labelRes)
                }
            },
            modifier = Modifier.size(26.dp).alpha(guestLockAlpha)
        )
    }
}






