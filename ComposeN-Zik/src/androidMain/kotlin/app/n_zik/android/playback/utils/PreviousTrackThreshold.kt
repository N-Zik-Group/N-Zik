package app.n_zik.android.playback.utils

import androidx.media3.common.Player

/** A blank threshold and zero both mean to go to the previous item whenever one exists. */
internal fun parsePreviousTrackThreshold(raw: String): Int? {
    val value = raw.trim()
    return when {
        value.isEmpty() -> 0
        value.all(Char::isDigit) -> value.toIntOrNull()
        else -> null
    }
}

internal fun shouldRestartTrackOnPrevious(
    hasPreviousItem: Boolean,
    positionMs: Long,
    thresholdSeconds: Int,
): Boolean = !hasPreviousItem || (thresholdSeconds > 0 && positionMs > thresholdSeconds * 1_000L)

internal fun Player.handleTransportPrevious(
    threshold: String,
    carouselNavigation: ((Boolean) -> Boolean)?,
): Boolean {
    val position = currentPosition
    if (shouldRestartTrackOnPrevious(hasPreviousMediaItem(), position, parsePreviousTrackThreshold(threshold) ?: 0)) {
        if (position == 0L || !isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) return false
        seekTo(0)
        return true
    }
    return carouselNavigation?.invoke(false) == true || playPreviousIfAvailable()
}
