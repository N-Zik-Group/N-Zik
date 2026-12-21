package app.n_zik.android.feature.player.screen.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.n_zik.android.feature.player.components.sheet.PLAYER_SHEET_HANDOVER_PROGRESS
import app.n_zik.android.feature.player.options.PendingMiniPlayerAction
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.data.settings.rememberPreference

/** Restores overlay preferences when the retained player crosses the handover threshold. */
@Composable
internal fun rememberPlayerOverlayVisibility(
    playerSheetState: PlayerSheetState,
    pendingAction: State<PendingMiniPlayerAction?>,
    suppressSavedRestoreOnNextOpenState: MutableState<Boolean>,
    showLyricsState: MutableState<Boolean>,
    showVisualizerState: MutableState<Boolean>,
): State<Boolean> {
    var suppressSavedRestoreOnNextOpen by suppressSavedRestoreOnNextOpenState
    var isShowingLyrics by showLyricsState
    var isShowingVisualizer by showVisualizerState
    val shouldRememberVisualizerState by rememberPreference("showVisualizerStateKey", false)
    val shouldRememberLyricsState by rememberPreference("showLyricsStateKey", false)
    var savedVisualizerState by rememberPreference("saveVisualizerStateKey", false)
    var savedLyricsState by rememberPreference("saveLyricsStateKey", false)

    val visibility = remember {
        derivedStateOf { playerSheetState.progress > PLAYER_SHEET_HANDOVER_PROGRESS }
    }
    val playerContentVisible by visibility

    LaunchedEffect(playerContentVisible) {
        if (playerContentVisible && pendingAction.value == null) {
            if (suppressSavedRestoreOnNextOpen) {
                suppressSavedRestoreOnNextOpen = false
                return@LaunchedEffect
            }
            if (shouldRememberVisualizerState) {
                isShowingVisualizer = savedVisualizerState
            }
            if (shouldRememberLyricsState) {
                isShowingLyrics = savedLyricsState
            }
        }
    }

    LaunchedEffect(playerContentVisible) {
        if (!playerContentVisible) {
            suppressSavedRestoreOnNextOpen = false
            if (!shouldRememberLyricsState) {
                isShowingLyrics = false
            }
            if (!shouldRememberVisualizerState) {
                isShowingVisualizer = false
            }
        }
    }

    LaunchedEffect(isShowingVisualizer) {
        if (shouldRememberVisualizerState) {
            savedVisualizerState = isShowingVisualizer
        }
        if (isShowingVisualizer) {
            isShowingLyrics = false
        }
    }
    LaunchedEffect(isShowingLyrics) {
        if (shouldRememberLyricsState) {
            savedLyricsState = isShowingLyrics
        }
        if (isShowingLyrics) {
            isShowingVisualizer = false
        }
    }

    return visibility
}
