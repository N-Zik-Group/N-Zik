package app.n_zik.android.feature.player.components.queue

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Icon as ToolbarIcon

object QueueToolBarState {
    var mediaItemCount by mutableIntStateOf(0)
    var recommendationCount by mutableIntStateOf(0)
    var smartShuffleLoading by mutableStateOf(false)
    internal var selectionActive by mutableStateOf(false)
    internal var dragInProgress by mutableStateOf(false)
    var buttons: List<Button> by mutableStateOf(emptyList())
    var queueArrow: ToolbarIcon? = null
    var onBarClick: () -> Unit = {}
    var isVisible by mutableIntStateOf(0)

    fun reset() {
        mediaItemCount = 0
        recommendationCount = 0
        smartShuffleLoading = false
        selectionActive = false
        dragInProgress = false
        buttons = emptyList()
        queueArrow = null
        onBarClick = {}
        isVisible = 0
    }
}
