package app.n_zik.android.feature.player.screen.queue

import androidx.media3.common.Timeline

import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.feature.player.components.queue.PlayerQueueRow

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
