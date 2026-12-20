package app.n_zik.android.ui.screens.player.queue

import androidx.media3.common.Timeline

import app.n_zik.android.components.tab.controls.ItemSelector
import app.n_zik.android.components.player.queue.PlayerQueueRow

internal fun selectedPlayerQueueWindows(
    itemSelector: ItemSelector<Any>,
    filterQuery: String,
    windowsInQueue: List<Timeline.Window>,
    queueSearchPending: Boolean,
    rowsOnDisplay: List<PlayerQueueRow>,
): List<Timeline.Window> {
    val candidates = when {
        !itemSelector.isActive || filterQuery.isBlank() -> windowsInQueue
        queueSearchPending -> emptyList()
        else -> rowsOnDisplay.map { it.window }
    }
    return itemSelector.actionTargets(candidates, { it }, { it.uid }, selectionOrder = true)
}
