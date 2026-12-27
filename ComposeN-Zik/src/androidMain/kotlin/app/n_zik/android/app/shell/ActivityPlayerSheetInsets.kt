package app.n_zik.android.app.shell

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged

import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.design.layout.PlayerAwareInsetsTracker

@Composable
internal fun rememberActivityPlayerSheetInsets(
    playerSheetState: PlayerSheetState,
    windowsInsets: WindowInsets,
    bottomDp: Dp,
    isPlayerSheetExpanded: MutableState<Boolean>,
): State<WindowInsets> {
    LaunchedEffect(playerSheetState) {
        snapshotFlow { playerSheetState.progress > 0.01f }
            .distinctUntilChanged()
            .collect { isPlayerSheetExpanded.value = it }
    }

    // Only the sheet follows a dismissal drag. Resizing Home on every pixel stalls input.
    return remember(windowsInsets, bottomDp, playerSheetState) {
        val insetsTracker = PlayerAwareInsetsTracker(
            baseInsets = windowsInsets.only(
                WindowInsetsSides.Horizontal + WindowInsetsSides.Top
            ),
            lowerBound = bottomDp,
            upperBound = playerSheetState.collapsedBound,
        )
        derivedStateOf { insetsTracker.resolve(playerSheetState.reservedHeight) }
    }

}
