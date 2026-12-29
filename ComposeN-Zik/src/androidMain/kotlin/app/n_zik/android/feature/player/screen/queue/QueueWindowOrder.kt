package app.n_zik.android.feature.player.screen.queue

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import sh.calvin.reorderable.ReorderableLazyGridState
import sh.calvin.reorderable.rememberReorderableLazyGridState
import app.n_zik.android.feature.player.components.queue.QueueToolBarState
import app.n_zik.android.playback.controls.DisposableListener
import app.n_zik.android.playback.controls.windows

/** Keep the same occurrence identifiers during a drag, even for repeated songs. */
@UnstableApi
internal class QueueWindowOrder(timeline: Timeline) {
    var windows by mutableStateOf(timeline.windows)
        private set
    private var pendingDragOrder by mutableStateOf<List<Timeline.Window>?>(null)
    private var isDragging by mutableStateOf(false)
    private var dragInfo by mutableStateOf<Pair<Int, Int>?>(null)

    val hasLocalOrder: Boolean get() = isDragging || pendingDragOrder === windows

    fun onTimelineChanged(timeline: Timeline) {
        if (!isDragging) windows = timeline.windows
    }

    fun move(fromKey: Any, toKey: Any, locked: Boolean) {
        if (locked) return
        val fromIndex = windows.indexOfFirst { it.uid.toString() == fromKey }
        val toIndex = windows.indexOfFirst { it.uid.toString() == toKey }
        if (fromIndex < 0 || toIndex < 0) return
        dragInfo = (dragInfo?.first ?: fromIndex) to toIndex
        val moved = windows.toMutableList()
        moved.add(toIndex, moved.removeAt(fromIndex))
        windows = moved
        pendingDragOrder = windows
    }

    fun onDragChanged(dragging: Boolean, locked: Boolean, player: Player) {
        if (!dragging) {
            val move = dragInfo
            if (move != null && !locked) player.moveMediaItem(move.first, move.second)
            dragInfo = null
        }
        isDragging = dragging
    }
}

@UnstableApi
@Composable
internal fun rememberQueueWindowOrder(player: Player): QueueWindowOrder {
    val order = remember { QueueWindowOrder(player.currentTimeline) }
    player.DisposableListener {
        object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                order.onTimelineChanged(timeline)
            }
        }
    }
    return order
}

@UnstableApi
@Composable
internal fun rememberQueueDragState(
    lazyGridState: LazyGridState,
    order: QueueWindowOrder,
    player: Player,
    guestLocked: Boolean,
    preview: Boolean,
): ReorderableLazyGridState {
    val state = rememberReorderableLazyGridState(lazyGridState) { from, to ->
        order.move(from.key, to.key, guestLocked)
    }
    LaunchedEffect(state.isAnyItemDragging) {
        val dragging = state.isAnyItemDragging
        order.onDragChanged(dragging, guestLocked, player)
        if (!preview) QueueToolBarState.dragInProgress = dragging
    }
    return state
}
