package app.n_zik.android.feature.player.screen.miniplayer

import android.content.Context
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.media3.common.Player
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import app.n_zik.android.feature.player.components.gestures.SwipeActionLatch
import app.n_zik.android.feature.player.components.miniplayer.MiniPlayerSwipeAction
import app.n_zik.android.feature.player.components.miniplayer.miniPlayerSwipeAction
import app.n_zik.android.design.swipe.swipeActionThreshold
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.feature.player.options.MiniPlayerType
import app.n_zik.android.core.coroutines.NzikDispatchers

@OptIn(ExperimentalMaterial3Api::class)
internal class MiniPlayerSwipeState(
    val dismissState: SwipeToDismissBoxState,
    val latch: SwipeActionLatch,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberMiniPlayerSwipeState(
    sheetProgress: () -> Float,
    miniPlayerType: MiniPlayerType,
    player: Player,
    context: Context,
    hapticFeedback: HapticFeedback,
): MiniPlayerSwipeState {
    // rememberSwipeToDismissBoxState keeps the confirmValueChange it got at the first composition:
    // read what the swipe needs through these, or it uses the sheet and mini-player type of that

    // first composition. The song is not taken from composition at all: it is read from the player
    // when the swipe happens (issue #816: swipe-to-like liked the first song of the queue).
    val swipeSheetProgress by rememberUpdatedState(sheetProgress)
    val swipeMiniPlayerType by rememberUpdatedState(miniPlayerType)
    val swipePlayer by rememberUpdatedState(player)
    val swipeContext by rememberUpdatedState(context)
    // The callback is called again on every drag delta once the finger reaches the end anchor (it
    // never settles, as it answers false): run the action once per gesture (issue #818)
    val swipeActionLatch = remember { SwipeActionLatch() }
    // Listen Together guest lock (spec-listen-together-guest-lock-hardening): the like swipe
    // stays available for a guest in a room; seek swipes reach the central guard, which

    // no-ops them and shows the throttled toast.

    val dismissState = rememberSwipeToDismissBoxState(
        positionalThreshold = ::swipeActionThreshold,
        confirmValueChange = { value ->
            if (swipeSheetProgress() > 0f) return@rememberSwipeToDismissBoxState false

            val action = miniPlayerSwipeAction(value, swipeMiniPlayerType == MiniPlayerType.Essential)
            if (action != null && swipeActionLatch.tryFire()) {
                val activePlayer = swipePlayer
                when (action) {
                    MiniPlayerSwipeAction.LikeCurrentSong -> activePlayer.currentMediaItem?.let { current ->
                        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                            YouTubeSync.rotateSongLikeState( swipeContext, current )
                        }
                    }

                    MiniPlayerSwipeAction.SeekToPrevious -> activePlayer.seekToPrevious()
                    MiniPlayerSwipeAction.SeekToNext -> activePlayer.seekToNext()
                }

                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            }

            return@rememberSwipeToDismissBoxState false
        }
    )

    // Back at rest means the gesture is over: rearm the latch. The offset is not readable before
    // the first layout, which is also a state at rest.
    LaunchedEffect(dismissState) {
        snapshotFlow {
            try { dismissState.requireOffset() == 0f } catch (e: IllegalStateException) { true }
        }
            .distinctUntilChanged()
            .filter { atRest -> atRest }
            .collect { swipeActionLatch.release() }
    }

    // Once the action ran the swipe is off (see gesturesEnabled): send the box back to its position.
    // It comes back on when the box is at rest, which releases the latch above.
    LaunchedEffect(swipeActionLatch.isFired) {
        if (swipeActionLatch.isFired) dismissState.reset()
    }

    // The action changes the content (new title, like icon), which recomputes the swipe anchors,
    // so the state can settle in a dismissed direction and stay displaced (gestures off

    // until back at rest). Bring the mini-player back to its position.
    LaunchedEffect(dismissState) {
        snapshotFlow { dismissState.settledValue }
            .filter { settled -> settled != SwipeToDismissBoxValue.Settled }
            .collect { dismissState.reset() }
    }

    return remember(dismissState, swipeActionLatch) {
        MiniPlayerSwipeState(dismissState, swipeActionLatch)
    }
}
