@file:OptIn(UnstableApi::class)

package app.n_zik.android.feature.player.screen.controls

import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.feature.player.menu.PlaybackSettingsMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.player.components.background.rememberPlayerBackdropRegionColor
import app.n_zik.android.feature.player.components.controls.PlayerTransportCenter
import app.n_zik.android.feature.player.components.controls.playerTransportBackdrop
import app.n_zik.android.feature.player.components.controls.playerTransportLayout
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.playbackSpeedKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.playerPlayButtonTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.feature.player.screen.components.controls.ControlsEssential
import app.n_zik.android.feature.player.screen.components.controls.ControlsModern
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.playback.controls.shouldBePlaying

@Composable
fun GetControls(
    binder: PlayerServiceModern.Binder?,
    player: Player,
    position: () -> Long,
    shouldBePlaying: Boolean,
    isBuffering: Boolean,
    likedAt: Long?,
    mediaId: String,
    onBlurScaleChange: (Float) -> Unit,
    dynamicColorPalette: ColorPalette,
    timelineHorizontalInset: Dp = 0.dp,
) {
    val playerControlsType by rememberPreference(playerControlsTypeKey, PlayerControlsType.Essential)
    val playerPlayButtonType by rememberPreference(
        playerPlayButtonTypeKey,
        PlayerPlayButtonType.CircularRibbed
    )
    // Issue #881 (gh-881): tolerant saver (spec M5).
    var isRotated by rememberSaveable(saver = TolerantBoolStateSaver("getControls.isRotated")) { mutableStateOf(false) }
    val rotationAngle by animateFloatAsState(
        targetValue = if (isRotated) 360F else 0f,
        animationSpec = tween(durationMillis = 200), label = ""
    )
    val playerBackgroundColors by rememberPreference(
        playerBackgroundColorsKey,
        PlayerBackgroundColors.AnimatedGradient
    )

    val isGradientBackgroundEnabled = playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient ||
            playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient

    var playbackSpeed by rememberPreference(playbackSpeedKey, 1f)

    val menuState = LocalMenuState.current
    val menuStyle = rememberPreference(menuStyleKey, MenuStyle.List)

    val playbackSettingsMenu = remember(binder, menuState, menuStyle) {
        binder?.let { PlaybackSettingsMenu.create(
            binder = binder,
            menuState = menuState,
            styleState = menuStyle,
            onDismiss = { menuState.hide() },
            onBlurScaleChange = onBlurScaleChange
        ) }
    }

    var transportRegion by remember { mutableStateOf<Rect?>(null) }
    val surface = rememberPlayerBackdropRegionColor(transportRegion, useLocalSample = true)
    val transportContent: @Composable () -> Unit = {
    PlayerTransportCenter {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier
            .playerTransportLayout(timelineHorizontalInset)
            .fillMaxWidth()
            .playerTransportBackdrop()
            .onGloballyPositioned { transportRegion = it.boundsInWindow() }
    ) {

        if (playerControlsType == PlayerControlsType.Essential)
            ControlsEssential(
                binder = binder,
                player = player,
                position = position,
                playbackSpeed = playbackSpeed,
                shouldBePlaying = shouldBePlaying,
                isBuffering = isBuffering,
                likedAt = likedAt,
                mediaId = mediaId,
                playerPlayButtonType = playerPlayButtonType,
                isGradientBackgroundEnabled = isGradientBackgroundEnabled,
                onShowSpeedPlayerDialog = { playbackSettingsMenu?.let { menuState.display { it.MenuComponent() } } },
                dynamicColorPalette = dynamicColorPalette
            )

        if (playerControlsType == PlayerControlsType.Modern)
            ControlsModern(
                binder = binder,
                player = player,
                position = position,
                playbackSpeed = playbackSpeed,
                shouldBePlaying = shouldBePlaying,
                isBuffering = isBuffering,
                playerPlayButtonType = playerPlayButtonType,
                isGradientBackgroundEnabled = isGradientBackgroundEnabled,
                onShowSpeedPlayerDialog = { playbackSettingsMenu?.let { menuState.display { it.MenuComponent() } } },
                dynamicColorPalette = dynamicColorPalette
            )
    }
    }
    }
    SurfaceForegroundContent(surface, content = transportContent)
}
