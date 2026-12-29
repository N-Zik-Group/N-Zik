package app.n_zik.android.feature.player.screen.miniplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.playback.toggleExplicitRadio
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.settings.autoLoadSongsInQueueKey
import app.n_zik.android.data.settings.discoverKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.icons.discoverButtonIconRes
import app.n_zik.android.design.icons.radioButtonIcon
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock as guestLockState
import app.n_zik.android.feature.player.components.controls.rememberPlayerSkipAvailability
import app.n_zik.android.feature.player.components.miniplayer.GlassMiniPlayerIconButton
import app.n_zik.android.feature.player.components.queue.LocalQueueSmartShuffle
import app.n_zik.android.feature.player.options.MiniPlayerButton
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.playback.controls.shuffleQueue
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.playback.utils.seekPreviousIfAvailable

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun MiniPlayerSkipButton(
    button: MiniPlayerButton,
    controlsColorText: Color,
    rotationAngle: Float,
    player: Player,
    rotateIfEnabled: () -> Unit,
) {
    val listenTogetherGuestLock by guestLockState
    val skipAvailability by rememberPlayerSkipAvailability(player)
    val previous = button == MiniPlayerButton.SkipBack
    val available = if (previous) skipAvailability.previous else skipAvailability.next
    val enabled = !listenTogetherGuestLock && available
    GlassMiniPlayerIconButton(
        icon = button.iconRes,
        color = controlsColorText,
        contentDescription = stringResource(button.labelRes),
        enabled = enabled,
        onClick = {
            if (!listenTogetherGuestLock) {
                val moved = if (previous) player.seekPreviousIfAvailable() else player.playNextIfAvailable()
                if (moved) rotateIfEnabled()
            }
        },
        rotationAngle = rotationAngle,
        alpha = if (enabled) 1f else 0.38f,
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun MiniPlayerShuffleButton(
    controlsColorText: Color,
    rotationAngle: Float,
    player: Player,
    binder: PlayerServiceModern.Binder?,
    rotateIfEnabled: () -> Unit,
) {
    val listenTogetherGuestLock by guestLockState
    val skipAvailability by rememberPlayerSkipAvailability(player)
    val enabled = !listenTogetherGuestLock && skipAvailability.shuffle
    GlassMiniPlayerIconButton(
        contentDescription = stringResource(MiniPlayerButton.Shuffle.labelRes),
        preserveNativeGeometry = true,
        icon = shuffleButtonIcon(),
        color = controlsColorText,
        enabled = enabled,
        onClick = {
            if (enabled && player.shuffleQueue()) {
                binder?.triggerShuffleOkFlash()
                rotateIfEnabled()
            }
        },
        rotationAngle = rotationAngle,
        alpha = guestLockedAlpha(!enabled)
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun MiniPlayerSmartShuffleButton(
    controlsColorText: Color,
    rotationAngle: Float,
) {
    val listenTogetherGuestLock by guestLockState
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)
    val smartShuffle = LocalQueueSmartShuffle.current.takeIf { LocalThemePreview.current == null }
    GlassMiniPlayerIconButton(
        icon = MiniPlayerButton.SmartShuffle.iconRes,
        color = if (smartShuffle?.active == true || smartShuffle?.loading == true) {
            controlsColorText
        } else colorPalette().textDisabled,
        contentDescription = stringResource(MiniPlayerButton.SmartShuffle.labelRes),
        enabled = smartShuffle?.enabled == true && !listenTogetherGuestLock && !smartShuffle.loading,
        onClick = { smartShuffle?.toggle?.invoke() },
        rotationAngle = rotationAngle,
        alpha = guestLockAlpha,
        preserveNativeGeometry = true,
        loading = smartShuffle?.loading == true,
        selected = smartShuffle?.active ?: false,
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun MiniPlayerRepeatButton(
    controlsColorText: Color,
    rotationAngle: Float,
    player: Player,
    rotateIfEnabled: () -> Unit,
) {
    val listenTogetherGuestLock by guestLockState
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)
    var currentRepeatMode by remember(player) { mutableIntStateOf(player.repeatMode) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRepeatModeChanged(repeatMode: Int) { currentRepeatMode = repeatMode }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val queueLoopType = QueueLoopType.from(currentRepeatMode)
    GlassMiniPlayerIconButton(
        contentDescription = stringResource(MiniPlayerButton.Repeat.labelRes),
        preserveNativeGeometry = true,
        icon = queueLoopType.iconId,
        color = if (queueLoopType != QueueLoopType.Default) controlsColorText else colorPalette().textDisabled,
        enabled = !listenTogetherGuestLock,
        onClick = {
            if (!listenTogetherGuestLock) {
                val next = queueLoopType.next()
                player.repeatMode = next.type
                currentRepeatMode = player.repeatMode
                if (currentRepeatMode == next.type) {
                    rotateIfEnabled()
                } else Toaster.e(R.string.common_error_title)
            }
        },
        rotationAngle = rotationAngle,
        alpha = guestLockAlpha
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun MiniPlayerRadioButton(
    controlsColorText: Color,
    rotationAngle: Float,
    mediaItem: MediaItem?,
    binder: PlayerServiceModern.Binder?,
    rotateIfEnabled: () -> Unit,
) {
    val listenTogetherGuestLock by guestLockState
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)
    val isRadioActive = binder?.isRadioActive == true
    val offlineMode by OfflineMode.rememberEnabled()
    val radioSeed = mediaItem?.takeUnless { offlineMode || it.isLocal }
    val radioAvailable = binder != null && (isRadioActive || radioSeed != null)
    GlassMiniPlayerIconButton(
        contentDescription = stringResource(
            if (isRadioActive) R.string.radio_action_stop else R.string.radio_action_start
        ),
        preserveNativeGeometry = true,
        icon = radioButtonIcon(),
        color = if (isRadioActive) controlsColorText else colorPalette().textDisabled,
        enabled = !listenTogetherGuestLock && radioAvailable,
        onClick = {
            if (binder?.toggleExplicitRadio { radioSeed } == true) rotateIfEnabled()
        },
        rotationAngle = rotationAngle,
        alpha = guestLockAlpha
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun MiniPlayerDiscoverButton(
    controlsColorText: Color,
    rotationAngle: Float,
    binder: PlayerServiceModern.Binder?,
    rotateIfEnabled: () -> Unit,
) {
    val listenTogetherGuestLock by guestLockState
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)
    val offlineMode by OfflineMode.rememberEnabled()
    if (offlineMode) return
    val discoverIsEnabled by rememberPreference(discoverKey, false)
    val isAutoFillEnabled by rememberPreference(autoLoadSongsInQueueKey, true)
    val isDiscoverClickable = binder != null && (binder.isRadioActive || isAutoFillEnabled)

    GlassMiniPlayerIconButton(
        contentDescription = stringResource(MiniPlayerButton.Discover.labelRes),
        preserveNativeGeometry = true,
        icon = discoverButtonIconRes(discoverIsEnabled),
        color = if (discoverIsEnabled && isDiscoverClickable) controlsColorText else colorPalette().textDisabled,
        enabled = !listenTogetherGuestLock && isDiscoverClickable,
        onClick = {
            binder?.service?.toggleDiscover()
            rotateIfEnabled()
        },
        onLongClick = { Toaster.i(R.string.queue_discover_description) },
        rotationAngle = rotationAngle,
        alpha = (if (isDiscoverClickable) 1f else 0.4f) * guestLockAlpha
    )
}
