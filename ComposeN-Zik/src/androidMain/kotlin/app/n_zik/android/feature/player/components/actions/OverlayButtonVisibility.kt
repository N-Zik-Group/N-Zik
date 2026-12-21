package app.n_zik.android.feature.player.components.actions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/** A tap on a hidden overlay reveals its buttons before the usual background action. */
internal class OverlayButtonVisibility {
    var visible by mutableStateOf(true)
        private set
    var interaction by mutableIntStateOf(0)
        private set

    fun reveal() {
        visible = true
        interaction++
    }

    suspend fun hideAfterDelay() {
        delay(3_000)
        visible = false
    }
}

@Composable
internal fun rememberOverlayButtons(autoHide: Boolean, keepVisible: Boolean): OverlayButtonVisibility {
    val buttons = remember(autoHide, keepVisible) { OverlayButtonVisibility() }
    LaunchedEffect(buttons, buttons.interaction) {
        if (autoHide && !keepVisible) buttons.hideAfterDelay()
    }
    return buttons
}
