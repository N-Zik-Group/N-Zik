package app.n_zik.android.design.sliders

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import timber.log.Timber

internal fun seekPosition(x: Float, width: Int, minimum: Long, maximum: Long): Long? =
    if (width <= 0 || maximum < minimum) null else (x / width * (maximum - minimum) + minimum).roundToLong()

internal inline fun seekWidth(readWidth: () -> Int): Int = try {
    readWidth()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: IllegalStateException) {
    Timber.tag("SeekGestures").w("Cannot read detached seek width")
    0
}

/** Millisecond timelines preserve fractional movement between successive events. */
internal fun Modifier.seekDrags(
    minimumValue: Long,
    maximumValue: Long,
    isDragging: MutableTransitionState<Boolean>,
    onDrag: (Long) -> Unit,
    onDragEnd: () -> Unit,
): Modifier = this
    .pointerInput(minimumValue, maximumValue) {
        if (maximumValue < minimumValue) return@pointerInput

        var acc = 0f

        try {
            fun finishDrag() {
                isDragging.targetState = false
                acc = 0f
                onDragEnd()
            }

            detectHorizontalDragGestures(
                onDragStart = {
                    isDragging.targetState = true
                },
                onHorizontalDrag = { _, delta ->
                    val width = seekWidth { size.width }
                    if (width <= 0) return@detectHorizontalDragGestures
                    acc += delta / width * (maximumValue - minimumValue)
                    if (acc !in -1f..1f) {
                        onDrag(acc.toLong())
                        acc -= acc.toLong()
                    }
                },
                onDragEnd = ::finishDrag,
                onDragCancel = ::finishDrag,
            )
        } finally {
            isDragging.targetState = false
        }
    }

internal fun Modifier.seekGestures(
    minimumValue: Long,
    maximumValue: Long,
    isDragging: MutableTransitionState<Boolean>,
    onDragStart: (Long) -> Unit,
    onDrag: (Long) -> Unit,
    onDragEnd: () -> Unit,
    onPressCancel: () -> Unit,
): Modifier = seekDrags(minimumValue, maximumValue, isDragging, onDrag, onDragEnd)
    .pointerInput(minimumValue, maximumValue) {
        if (maximumValue < minimumValue) return@pointerInput

        awaitEachGesture {
            val down = awaitFirstDown()
            val position = seekPosition(down.position.x, seekWidth { size.width }, minimumValue, maximumValue)
                ?: return@awaitEachGesture
            down.consume()
            onDragStart(position)
            var released = false
            try {
                val up = waitForUpOrCancellation()
                if (up != null && seekWidth { size.width } > 0) {
                    up.consume()
                    released = true
                    onDragEnd()
                }
            } finally {
                // A horizontal drag consumes the tap and takes ownership of the preview.
                if (!released && !isDragging.targetState) onPressCancel()
            }
        }
    }
