package app.n_zik.android.feature.player.screen.components.controls

import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.data.settings.jumpPreviousKey
import app.n_zik.android.data.settings.playerControlsColorsKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.material.surfaces.surfaceSourcePalette
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock as guestLockState
import app.n_zik.android.feature.player.components.artwork.LocalCarouselButtonNavigation
import app.n_zik.android.feature.player.components.artwork.monochromeControlsColor
import app.n_zik.android.feature.player.components.controls.rememberPlayerSkipAvailability
import app.n_zik.android.feature.player.components.controls.trySkip
import app.n_zik.android.feature.player.options.PlayerControlsColors
import app.n_zik.android.playback.services.PlayerServiceModern

@Composable
internal fun transportControlColor(dynamicColorPalette: ColorPalette): Color {
    val playerControlsColors by rememberPreference(playerControlsColorsKey, PlayerControlsColors.Monochrome)
    return when (playerControlsColors) {
        PlayerControlsColors.Cover -> dynamicColorPalette.accent
        PlayerControlsColors.Monochrome -> monochromeControlsColor(surfaceSourcePalette())
        else -> colorPalette().accent
    }
}

@AndroidOptIn(UnstableApi::class)
private fun toggleTransportPlayback(player: Player, binder: PlayerServiceModern.Binder?, shouldBePlaying: Boolean) {
    if (shouldBePlaying) {
        if (binder == null) player.pause() else binder.gracefulPause()
    } else {
        if (binder == null) player.play() else binder.gracefulPlay()
    }
}

@Stable
internal class TransportControlActions(
    val previousEnabled: Boolean,
    val nextEnabled: Boolean,
    val skip: (Boolean) -> Unit,
    val togglePlayback: () -> Unit,
    val showSpeedDialog: () -> Unit,
    val rotate: () -> Unit,
)

@AndroidOptIn(UnstableApi::class)
@Composable
internal fun transportControlActions(
    player: Player,
    binder: PlayerServiceModern.Binder?,
    shouldBePlaying: Boolean,
    rotation: MutableState<Boolean>,
    onShowSpeedPlayerDialog: () -> Unit,
): TransportControlActions {
    val effectRotationEnabled by rememberPreference(effectRotationKey, false)
    val jumpPrevious by rememberPreference(jumpPreviousKey, "3")
    val listenTogetherGuestLock by guestLockState
    val context = LocalContext.current
    val skipAvailability by rememberPlayerSkipAvailability(player)
    val carouselNavigation = LocalCarouselButtonNavigation.current
    val rotate: () -> Unit = {
        if (effectRotationEnabled) rotation.value = !rotation.value
    }
    return TransportControlActions(
        previousEnabled = !listenTogetherGuestLock && skipAvailability.previous,
        nextEnabled = !listenTogetherGuestLock && skipAvailability.next,
        skip = { forward ->
            if (skipAvailability.trySkip(player, forward, listenTogetherGuestLock, carouselNavigation) { jumpPrevious }) {
                rotate()
            }
        },
        togglePlayback = {
            toggleTransportPlayback(player, binder, shouldBePlaying)
            rotate()
        },
        showSpeedDialog = {
            if (listenTogetherGuestLock) ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
            else onShowSpeedPlayerDialog()
        },
        rotate = rotate,
    )
}
