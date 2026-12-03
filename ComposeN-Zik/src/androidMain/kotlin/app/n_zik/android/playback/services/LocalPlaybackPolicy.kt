package app.n_zik.android.playback.services

import android.content.ContentResolver
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

import app.n_zik.android.playback.exceptions.ExplicitContentException

internal fun Uri.isLocalPlaybackUri(): Boolean =
    scheme == ContentResolver.SCHEME_CONTENT || scheme == ContentResolver.SCHEME_FILE

internal fun String?.isCanonicalLocalPlaybackKey(): Boolean {
    val id = this?.removePrefix(LOCAL_KEY_PREFIX)?.toLongOrNull() ?: return false
    return id >= 0 && this == "$LOCAL_KEY_PREFIX$id"
}

@UnstableApi
internal fun MediaItem.canonicalLocalPlaybackKey(): String? {
    val source = localConfiguration ?: return null
    return source.customCacheKey.takeIf { source.uri.isLocalPlaybackUri() && it.isCanonicalLocalPlaybackKey() }
}

internal fun Throwable.isExplicitPlaybackRefusal(): Boolean =
    generateSequence(this) { it.cause }.take(16).any { it is ExplicitContentException }

/** Reloads affected local buffers while preserving the player's selected item and position. */
@UnstableApi
internal fun ExoPlayer.refreshLocalPlaybackPolicy(enabled: Boolean, changedMarkers: Map<String, Boolean>? = null): Boolean {
    val currentKey = currentMediaItem?.canonicalLocalPlaybackKey()
    val affectsCurrent = currentKey != null && (changedMarkers == null || currentKey in changedMarkers)
    val error = playerError
    if (affectsCurrent && error?.isExplicitPlaybackRefusal() == true &&
        (!enabled || changedMarkers?.get(currentKey) == false)
    ) {
        if (playWhenReady) playWhenReady = false
        prepare()
        return true
    }

    var refreshedRepeat = false
    if (affectsCurrent && error == null && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)) {
        if (!isPlaying || enabled && changedMarkers?.get(currentKey) == true) {
            // Media3 stop releases periods without changing the selection, position or play intent.
            stop()
            prepare()
            return true
        }
        val mode = repeatMode
        if (mode != Player.REPEAT_MODE_OFF &&
            currentTimeline.getNextWindowIndex(currentMediaItemIndex, mode, shuffleModeEnabled) == currentMediaItemIndex
        ) {
            // Changing the next window drops an already buffered second period of this window.
            repeatMode = Player.REPEAT_MODE_OFF
            repeatMode = mode
            refreshedRepeat = true
        }
    }

    return refreshPendingLocalPlaybackSources { changedMarkers == null || it in changedMarkers } || refreshedRepeat
}

/** Recreates upcoming local sources that could have opened under the previous policy. */
@UnstableApi
internal fun ExoPlayer.refreshPendingLocalPlaybackSources(affected: (String) -> Boolean = { true }): Boolean {
    if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) return false
    val ranges = currentTimeline.pendingLocalPlaybackRanges(currentMediaItemIndex, repeatMode, shuffleModeEnabled, affected)
    if (ranges.isEmpty()) return false

    val previousShuffle = shuffleOrder
    for (range in ranges) {
        val items = range.map(::getMediaItemAt)
        // ProgressiveMediaSource can update an unchanged URI and key without releasing its buffered period.
        removeMediaItems(range.first, range.last + 1)
        addMediaItems(range.first, items)
    }
    shuffleOrder = previousShuffle
    return true
}

@UnstableApi
private fun Timeline.pendingLocalPlaybackRanges(
    currentIndex: Int,
    repeatMode: Int,
    shuffle: Boolean,
    affected: (String) -> Boolean,
): List<IntRange> {
    if (currentIndex !in 0 until windowCount || repeatMode == Player.REPEAT_MODE_ONE) return emptyList()
    val window = Timeline.Window()
    val indices = mutableListOf<Int>()
    var index = getNextWindowIndex(currentIndex, repeatMode, shuffle)
    while (index != C.INDEX_UNSET && index != currentIndex) {
        getWindow(index, window)
        val key = window.mediaItem.canonicalLocalPlaybackKey()
        if (key != null && affected(key)) indices.add(index)
        // The first unresolved window can be opening. Later windows cannot yet have loaded past it.
        if (window.isPlaceholder) break
        index = getNextWindowIndex(index, repeatMode, shuffle)
    }
    val ranges = mutableListOf<IntRange>()
    for (target in indices.sorted()) {
        val previous = ranges.lastOrNull()
        if (previous != null && previous.last + 1 == target) {
            ranges[ranges.lastIndex] = previous.first..target
        } else {
            ranges.add(target..target)
        }
    }
    return ranges
}
