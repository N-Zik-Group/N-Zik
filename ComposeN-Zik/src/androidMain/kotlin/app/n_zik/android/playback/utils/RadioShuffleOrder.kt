package app.n_zik.android.playback.utils

import androidx.media3.common.Player
import androidx.media3.common.Timeline

internal fun extendedRadioShuffleOrder(
    timeline: Timeline,
    existingCount: Int,
    addedCount: Int,
): IntArray {
    val order = IntArray(existingCount + addedCount) { it }
    var next = timeline.getFirstWindowIndex(true)
    repeat(existingCount) { slot ->
        order[slot] = next
        next = timeline.getNextWindowIndex(next, Player.REPEAT_MODE_OFF, true)
    }
    return order
}
