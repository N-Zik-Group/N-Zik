package app.n_zik.android.feature.player.components.layout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.SubcomposeLayoutState

private const val PreparationSliceNanos = 2_000_000L

/** Prepare the hidden player between frames. A gesture or action takes over the same slot immediately. */
@Composable
internal fun FullPlayerContent(
    settledMediaId: String?,
    aboveMini: Boolean,
    pendingAction: Boolean,
    content: @Composable () -> Unit,
) {
    val layoutState = remember { SubcomposeLayoutState() }
    val currentContent by rememberUpdatedState(content)
    val player = remember<@Composable () -> Unit> {
        { Box(Modifier.fillMaxSize()) { currentContent() } }
    }
    var ready by remember { mutableStateOf(false) }
    val mount = shouldMountFullPlayer(ready, aboveMini, pendingAction)

    if (!ready) {
        if (mount) {
            SideEffect { ready = true }
        } else if (settledMediaId != null) {
            LaunchedEffect(layoutState, settledMediaId) {
                withFrameNanos { }
                val preparation = layoutState.createPausedPrecomposition(Unit, player)
                try {
                    while (!preparation.isComplete) {
                        val start = System.nanoTime()
                        if (preparation.resume { System.nanoTime() - start >= PreparationSliceNanos }) break
                        withFrameNanos { }
                    }
                    preparation.apply()
                    ready = true
                } finally {
                    if (!ready) preparation.cancel()
                }
            }
        }
    }

    SubcomposeLayout(layoutState, Modifier.fillMaxSize()) { constraints ->
        val scene = if (mount) subcompose(Unit, player).single().measure(constraints) else null
        layout(constraints.minWidth, constraints.minHeight) {
            scene?.place(0, 0)
        }
    }
}
