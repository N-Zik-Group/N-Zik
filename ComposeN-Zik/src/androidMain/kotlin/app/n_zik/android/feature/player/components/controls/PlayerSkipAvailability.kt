package app.n_zik.android.feature.player.components.controls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.media3.common.Player

import app.n_zik.android.playback.utils.handleTransportPrevious
import app.n_zik.android.playback.utils.playNextIfAvailable

/** Snapshot of the native commands needed by the transport controls. */
data class PlayerSkipAvailability(
    val next: Boolean,
    val previousItem: Boolean,
    val previous: Boolean,
    val shuffle: Boolean = false,
)

internal fun Player.skipAvailability() = PlayerSkipAvailability(
    next = isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM),
    previousItem = isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM),
    previous = isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS),
    shuffle = mediaItemCount > 1,
)

/** A carousel that accepts the tap owns the seek until the artwork settles. */
internal fun PlayerSkipAvailability.trySkip(
    player: Player,
    forward: Boolean,
    guestLocked: Boolean,
    carousel: ((Boolean) -> Boolean)?,
    previousThreshold: () -> String,
): Boolean {
    if (guestLocked) return false
    return if (forward) {
        next && (carousel?.invoke(true) == true || player.playNextIfAvailable())
    } else {
        previous && player.handleTransportPrevious(previousThreshold(), carousel)
    }
}

/** Track timeline, repeat and shuffle changes through the player's command events. */
@Composable
fun rememberPlayerSkipAvailability(player: Player): State<PlayerSkipAvailability> {
    val state = remember(player) { mutableStateOf(player.skipAvailability()) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                state.value = player.skipAvailability()
            }
            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                state.value = player.skipAvailability()
            }
        }
        player.addListener(listener)
        state.value = player.skipAvailability()
        onDispose { player.removeListener(listener) }
    }
    return state
}
