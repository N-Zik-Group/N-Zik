package app.n_zik.android.ui.screens.player.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.components.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.components.dialog.player.SleepTimerDialog
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.transport.endOfSongRemainingMs
import app.n_zik.android.utils.player.DisposableListener

@UnstableApi
@Composable
internal fun PlayerSleepTimerDialog(
    menuState: MenuState,
    visible: Boolean,
    player: Player,
    playerUpdateTrigger: Int,
    sleepTimerMillisLeft: () -> Long?,
    position: () -> Long,
    binder: PlayerServiceModern.Binder?,
    onDismiss: () -> Unit,
) {
    AboveMenuDialogPresence(menuState = menuState, visible = visible) {
        var speed by remember(player, playerUpdateTrigger) { mutableFloatStateOf(player.playbackParameters.speed) }
        player.DisposableListener(playerUpdateTrigger) {
            object : Player.Listener {
                override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                    speed = playbackParameters.speed
                }
            }
        }
        SleepTimerDialog(
            sleepTimerMillisLeft = sleepTimerMillisLeft(),
            timeRemaining = endOfSongRemainingMs(player.duration, position(), speed),
            onDismiss = onDismiss,
            onCancelSleepTimer = { binder?.cancelSleepTimer() },
            onStartSleepTimer = { time -> binder?.startSleepTimer(time) },
            onStartAtTrackEnd = { binder?.startSleepTimerAtTrackEnd() },
        )
    }
}
