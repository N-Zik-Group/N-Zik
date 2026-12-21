package app.n_zik.android.feature.player.screen.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

import app.n_zik.android.feature.player.options.PendingMiniPlayerAction
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState

internal class PlayerOverlayState(
    val showLyrics: MutableState<Boolean>,
    val showVisualizer: MutableState<Boolean>,
    val showQueue: MutableState<Boolean>,
    val showSleepTimer: MutableState<Boolean>,
)

@Composable
internal fun rememberPlayerContentVisibility(
    playerSheetState: PlayerSheetState,
    pendingAction: MutableState<PendingMiniPlayerAction?>,
    overlays: PlayerOverlayState,
): State<Boolean> {
    var isShowingLyrics by overlays.showLyrics
    var isShowingVisualizer by overlays.showVisualizer
    var showQueue by overlays.showQueue
    var isShowingSleepTimerDialog by overlays.showSleepTimer
    val showLyricsState = overlays.showLyrics
    val showVisualizerState = overlays.showVisualizer

    val suppressSavedRestoreOnNextOpenState = remember { mutableStateOf(false) }
    var suppressSavedRestoreOnNextOpen by suppressSavedRestoreOnNextOpenState

    LaunchedEffect(pendingAction.value) {
        when (pendingAction.value) {
            PendingMiniPlayerAction.Lyrics -> {
                suppressSavedRestoreOnNextOpen = true
                isShowingLyrics = !isShowingLyrics
                if (isShowingLyrics) {
                    isShowingVisualizer = false
                }
            }
            PendingMiniPlayerAction.Visualizer -> {
                suppressSavedRestoreOnNextOpen = true
                isShowingVisualizer = !isShowingVisualizer
                if (isShowingVisualizer) {
                    isShowingLyrics = false
                }
            }
            PendingMiniPlayerAction.Queue -> showQueue = true
            PendingMiniPlayerAction.SleepTimer -> isShowingSleepTimerDialog = true
            null -> {}
        }
        if (pendingAction.value != null) {
            pendingAction.value = null
        }
    }

    return rememberPlayerOverlayVisibility(
        playerSheetState = playerSheetState,
        pendingAction = pendingAction,
        suppressSavedRestoreOnNextOpenState = suppressSavedRestoreOnNextOpenState,
        showLyricsState = showLyricsState,
        showVisualizerState = showVisualizerState,
    )
}
