package app.n_zik.android.feature.player.screen.artwork

import android.content.Context
import androidx.compose.foundation.gestures.PressGestureScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

import app.n_zik.android.design.glass.feedback.rememberGlassRawPressFeedback
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock as listenTogetherGuestLockState
import app.n_zik.android.data.settings.DEFAULT_HOLD_TO_SPEED_UP_RATE
import app.n_zik.android.data.settings.HOLD_TO_SPEED_UP_RATE_RANGE
import app.n_zik.android.data.settings.holdToSpeedUpKey
import app.n_zik.android.data.settings.holdToSpeedUpRateKey
import app.n_zik.android.data.settings.rememberPreference

@Stable
internal class ThumbnailArtworkGestures(
    val coverModifier: @Composable () -> Modifier,
    val speedBoostActive: State<Boolean>,
    val speedBoostRate: Float,
)

@Composable
internal fun rememberThumbnailArtworkGestures(
    context: Context,
    player: Player,
    thumbnailTapEnabled: Boolean,
    onShowLyrics: (Boolean) -> Unit,
    onShowEqualizer: (Boolean) -> Unit,
    onShowStatsForNerds: (Boolean) -> Unit,
    onDoubleTap: () -> Unit,
): ThumbnailArtworkGestures {
    val holdToSpeedUp by rememberPreference(holdToSpeedUpKey, false)
    val savedBoostRate by rememberPreference(holdToSpeedUpRateKey, DEFAULT_HOLD_TO_SPEED_UP_RATE)
    val holdToSpeedUpRate = savedBoostRate.takeIf { it in HOLD_TO_SPEED_UP_RATE_RANGE }
        ?: DEFAULT_HOLD_TO_SPEED_UP_RATE
    val listenTogetherGuestLock by listenTogetherGuestLockState
    val haptic = LocalHapticFeedback.current

    val speedBoostActive = remember { mutableStateOf(false) }
    var isHoldingToSpeedUp by speedBoostActive
    var originalPlaybackSpeed by remember { mutableFloatStateOf(1f) }

    val startSpeedBoost = remember(player, listenTogetherGuestLock, holdToSpeedUpRate, context) {
        boost@{
            if (listenTogetherGuestLock) {
                ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
            } else if (player.isPlaying) {
                val playbackParameters = player.playbackParameters
                if (playbackParameters.speed >= holdToSpeedUpRate) return@boost
                originalPlaybackSpeed = playbackParameters.speed
                player.playbackParameters = PlaybackParameters(holdToSpeedUpRate, playbackParameters.pitch)
                isHoldingToSpeedUp = true
                try {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                } catch (_: Exception) {}
            }
        }
    }

    val stopSpeedBoost = remember(player) {
        {
            if (isHoldingToSpeedUp) {
                isHoldingToSpeedUp = false
                player.playbackParameters = PlaybackParameters(originalPlaybackSpeed, player.playbackParameters.pitch)
            }
        }
    }

    DisposableEffect(player) {
        onDispose {
            stopSpeedBoost()
        }
    }

    val coverPressFeedback = rememberGlassRawPressFeedback()

    val handleArtworkPress: suspend PressGestureScope.(Offset) -> Unit = { offset ->
        val pressScope = this
        coroutineScope {
            launch { coverPressFeedback.onPress(pressScope, offset) }
            try {
                tryAwaitRelease()
            } finally {
                stopSpeedBoost()
            }
        }
    }

    val handleArtworkLongPress = {
        if (holdToSpeedUp && player.isPlaying && !listenTogetherGuestLock) {
            startSpeedBoost()
        } else if (listenTogetherGuestLock) {
            ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
        } else {
            onShowStatsForNerds(true)
        }
    }

    val handleArtworkTap = if (thumbnailTapEnabled) {
        {
            if (!isHoldingToSpeedUp) {
                onShowLyrics(true)
                onShowEqualizer(false)
            }
        }
    } else null

    val handleArtworkDoubleTap = {
        if (!isHoldingToSpeedUp) {
            onDoubleTap()
        }
    }

    return ThumbnailArtworkGestures(
        coverModifier = {
            Modifier
                .then(coverPressFeedback.modifier())
                .pointerInput(thumbnailTapEnabled, holdToSpeedUp, holdToSpeedUpRate, listenTogetherGuestLock, player.isPlaying) {
                    detectTapGestures(
                        onPress = handleArtworkPress,
                        onLongPress = { handleArtworkLongPress() },
                        onTap = handleArtworkTap?.let { tap -> { tap() } },
                        onDoubleTap = { handleArtworkDoubleTap() }
                    )

                }
        },
        speedBoostActive = speedBoostActive,
        speedBoostRate = holdToSpeedUpRate,
    )
}
