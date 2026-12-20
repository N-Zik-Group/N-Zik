package app.n_zik.android.playback.utils

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.playback.services.streaming.playbackWindowUid

// Crossfade clones the playlist into a second player, where window UIDs can change.
internal data class RadioQueueEntry(val index: Int, val item: MediaItem)

internal data class RadioQueueTail(
    val entry: RadioQueueEntry,
    val firstItem: MediaItem,
    val itemCount: Int,
    val shuffleEnabled: Boolean,
    val seedWindow: Any?,
) {
    // Metadata edits preserve the window. Selecting the same song again creates a new one.
    fun matchesFill(other: RadioQueueTail?): Boolean =
        this == other || (other != null && seedWindow != null && seedWindow == other.seedWindow &&
            entry.item.mediaId == other.entry.item.mediaId && shuffleEnabled == other.shuffleEnabled)
}

internal data class RadioAutoFillPosition(val tail: RadioQueueTail, val remaining: Int, val hasPreviousBoundary: Boolean)

internal fun radioCurrentQueueEntry(player: Player): RadioQueueEntry? =
    player.currentMediaItem?.let { RadioQueueEntry(player.currentMediaItemIndex, it) }

@OptIn(UnstableApi::class)
internal fun radioQueueTail(player: Player, index: Int, forFill: Boolean = false): RadioQueueTail = RadioQueueTail(
    RadioQueueEntry(index, player.getMediaItemAt(index)),
    player.getMediaItemAt(0),
    player.mediaItemCount,
    player.shuffleModeEnabled,
    if (forFill && player.mediaItemCount == 1) player.playbackWindowUid() else null,
)

internal fun findRadioAutoFillPosition(
    player: Player,
    remainingThreshold: Int,
    previousBoundary: () -> RadioQueueEntry?,
): RadioAutoFillPosition? {
    if (player.repeatMode != Player.REPEAT_MODE_OFF) return null
    val count = player.mediaItemCount
    var index = player.currentMediaItemIndex
    if (index !in 0 until count) return null

    val shuffle = player.shuffleModeEnabled
    if (!shuffle && count - index > remainingThreshold + 1) return null

    val timeline = player.currentTimeline
    var hasPreviousBoundary = false
    val previous = previousBoundary()
    for (remaining in 0..remainingThreshold) {
        if (previous != null && index == previous.index && player.getMediaItemAt(index) == previous.item) {
            hasPreviousBoundary = true
        }
        val next = if (shuffle) {
            timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
        } else {
            (index + 1).takeIf { it < count } ?: C.INDEX_UNSET
        }
        if (next == C.INDEX_UNSET) {
            return RadioAutoFillPosition(radioQueueTail(player, index, forFill = true), remaining, hasPreviousBoundary)
        }
        index = next
    }
    return null
}
