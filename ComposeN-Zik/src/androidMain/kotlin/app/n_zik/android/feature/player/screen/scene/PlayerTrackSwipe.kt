package app.n_zik.android.feature.player.screen.scene

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.media3.common.Player

import app.n_zik.android.playback.controls.playNext
import app.n_zik.android.playback.controls.playPrevious

internal fun Modifier.playerTrackSwipe(
    player: Player,
    dragOffset: MutableState<Float>,
    swipeEnabled: () -> Boolean,
    threshold: () -> Float,
    tolerateDetachedSurface: Boolean = false,
): Modifier = pointerInput(Unit) {
    try {
        detectHorizontalDragGestures(
            onHorizontalDrag = { _, amount ->
                tolerateDetachedSwipe(tolerateDetachedSurface) { dragOffset.value += amount }
            },
            onDragStart = { dragOffset.value = 0f },
            onDragEnd = {
                tolerateDetachedSwipe(tolerateDetachedSurface) {
                    if (swipeEnabled()) {
                        // The transport commands enforce the Listen Together guest lock.
                        if (dragOffset.value > threshold()) player.playPrevious()
                        else if (dragOffset.value < -threshold()) player.playNext()
                    }
                }
            },
        )
    } catch (error: IllegalStateException) {
        if (!tolerateDetachedSurface) throw error
    }
}

private inline fun tolerateDetachedSwipe(allowed: Boolean, action: () -> Unit) {
    try {
        action()
    } catch (error: IllegalStateException) {
        if (!allowed) throw error
    }
}
