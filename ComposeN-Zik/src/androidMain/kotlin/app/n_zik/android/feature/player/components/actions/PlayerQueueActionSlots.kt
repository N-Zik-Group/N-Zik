package app.n_zik.android.feature.player.components.actions

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.playback.toggleExplicitRadio
import app.n_zik.android.data.settings.autoLoadSongsInQueueKey
import app.n_zik.android.data.settings.effectRotationDefault
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showButtonPlayerDiscoverKey
import app.n_zik.android.data.settings.showButtonPlayerLoopKey
import app.n_zik.android.data.settings.showButtonPlayerShuffleKey
import app.n_zik.android.data.settings.showButtonPlayerSmartShuffleKey
import app.n_zik.android.data.settings.showButtonPlayerStartRadioKey
import app.n_zik.android.design.icons.discoverButtonIconRes
import app.n_zik.android.design.icons.radioButtonIcon
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.feature.player.components.controls.rememberPlayerSkipAvailability
import app.n_zik.android.feature.player.components.queue.LocalQueueSmartShuffle
import app.n_zik.android.feature.player.components.queue.showPlayerSmartShuffle
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.playback.controls.shuffleQueue
import app.n_zik.android.playback.services.isLocal

@UnstableApi
@Composable
internal fun playerDiscoverSlot(
    buttonId: String,
    placedAtTop: Boolean,
    offlineMode: Boolean,
    ltGuestLocked: Boolean,
    discoverState: State<Boolean>,
): PlayerActionSlot? {
    val binder = LocalPlayerServiceBinder.current
    val showAction = playerActionVisible(placedAtTop, showButtonPlayerDiscoverKey, defaultVisible = false)
    val isAutoFillEnabled by rememberPreference(autoLoadSongsInQueueKey, true)
    if (!showAction || offlineMode) return null
    val discoverIsEnabled by discoverState
    val isDiscoverClickable = binder != null && (binder.isRadioActive || isAutoFillEnabled)
    return PlayerActionSlot(buttonId) {
        PlayerActionIcon(
            icon = discoverButtonIconRes(discoverIsEnabled),
            color = if (discoverIsEnabled && isDiscoverClickable) colorPalette().accent
                else colorPalette().textSecondary,
            enabled = !ltGuestLocked && isDiscoverClickable,
            contentDescription = stringResource(R.string.queue_discover_title),
            onClick = { binder?.service?.toggleDiscover() },
            onLongClick = { Toaster.i(R.string.queue_discover_description) },
            modifier = Modifier
                .size(24.dp)
                .alpha(if (isDiscoverClickable) 1f else 0.4f)
                .alpha(guestLockedAlpha(ltGuestLocked))
        )
    }
}

@UnstableApi
@Composable
internal fun playerLoopSlot(
    buttonId: String,
    placedAtTop: Boolean,
    ltGuestLocked: Boolean,
    queueLoopState: MutableState<QueueLoopType>,
    rotateState: MutableState<Boolean>,
): PlayerActionSlot? {
    if (!playerActionVisible(placedAtTop, showButtonPlayerLoopKey, defaultVisible = false)) return null
    var queueLoopType by queueLoopState
    val effectRotationEnabled by rememberPreference(effectRotationKey, effectRotationDefault)
    return PlayerActionSlot(buttonId) {
        PlayerActionIcon(
            icon = queueLoopType.iconId,
            contentDescription = stringResource(R.string.player_action_repeat),
            color = colorPalette().accent,
            enabled = !ltGuestLocked,
            onClick = {
                if (!ltGuestLocked) {
                    queueLoopType = queueLoopType.next()
                    if (effectRotationEnabled)
                        rotateState.value = !rotateState.value
                }
            },
            modifier = Modifier
                .size(24.dp)
                .alpha(guestLockedAlpha(ltGuestLocked))
        )
    }
}

@UnstableApi
@Composable
internal fun playerShuffleSlot(
    buttonId: String,
    placedAtTop: Boolean,
    ltGuestLocked: Boolean,
    player: Player,
): PlayerActionSlot? {
    if (!playerActionVisible(placedAtTop, showButtonPlayerShuffleKey, defaultVisible = true)) return null
    val binder = LocalPlayerServiceBinder.current
    return PlayerActionSlot(buttonId) {
        val availability by rememberPlayerSkipAvailability(player)
        val enabled = !ltGuestLocked && availability.shuffle
        PlayerActionIcon(
            icon = shuffleButtonIcon(),
            contentDescription = stringResource(R.string.player_action_shuffle),
            color = colorPalette().accent,
            enabled = enabled,
            onClick = {
                if (enabled && player.shuffleQueue()) binder?.triggerShuffleOkFlash()
            },
            modifier = Modifier
                .size(24.dp)
                .alpha(guestLockedAlpha(!enabled))
        )
    }
}

@UnstableApi
@Composable
internal fun playerSmartShuffleSlot(
    buttonId: String,
    placedAtTop: Boolean,
    ltGuestLocked: Boolean,
    mediaItem: MediaItem,
): PlayerActionSlot? {
    val preview = LocalThemePreview.current
    val smartShuffle = LocalQueueSmartShuffle.current.takeIf { preview == null }
    val showAction = playerActionVisible(placedAtTop, showButtonPlayerSmartShuffleKey, defaultVisible = false)
    val label = stringResource(R.string.recommendations_action_smart_shuffle)
    if (!showAction || (preview == null && !mediaItem.showPlayerSmartShuffle(smartShuffle != null))) return null
    return PlayerActionSlot(buttonId) {
        PlayerActionIcon(
            icon = R.drawable.smart_shuffle,
            color = when {
                smartShuffle?.active == true -> colorPalette().accent
                smartShuffle?.loading == true -> colorPalette().text
                else -> colorPalette().textDisabled
            },
            enabled = !ltGuestLocked && smartShuffle?.enabled == true,
            onClick = { smartShuffle?.toggle?.invoke() },
            modifier = Modifier.size(24.dp),
            contentDescription = label,
            loading = smartShuffle?.loading == true && preview == null,
            selected = smartShuffle?.active ?: false,
        )
    }
}

@UnstableApi
@Composable
internal fun playerRadioSlot(
    buttonId: String,
    placedAtTop: Boolean,
    offlineMode: Boolean,
    ltGuestLocked: Boolean,
    mediaItem: MediaItem,
): PlayerActionSlot? {
    val binder = LocalPlayerServiceBinder.current
    val showAction = playerActionVisible(placedAtTop, showButtonPlayerStartRadioKey, defaultVisible = false)
    val isRadioActive = binder?.isRadioActive == true
    val canStartRadio = !offlineMode && !mediaItem.isLocal
    if (!showAction || (!isRadioActive && !canStartRadio)) return null
    return PlayerActionSlot(buttonId) {
        PlayerActionIcon(
            icon = radioButtonIcon(),
            contentDescription = stringResource(
                if (isRadioActive) R.string.radio_action_stop else R.string.radio_action_start
            ),
            color = if (isRadioActive) colorPalette().accent else colorPalette().textSecondary,
            enabled = !ltGuestLocked && binder != null,
            onClick = {
                binder?.toggleExplicitRadio { mediaItem.takeIf { canStartRadio } }
            },
            modifier = Modifier
                .size(24.dp)
                .alpha(guestLockedAlpha(ltGuestLocked))
        )
    }
}
