package app.n_zik.android.playback.services.streaming

import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.EXPLICIT_BUNDLE_TAG
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.metadata.encodeModifiedSongTitle
import app.n_zik.android.data.metadata.hasExplicitClearPrefix
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.metadata.modifiedTitleMarker
import app.n_zik.android.data.metadata.withoutUntrustedExplicitClearPrefix
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX

private val canonicalRemoteId = Regex("[A-Za-z0-9_-]{11}")
private const val STORED_MODIFIED_TITLE_MARKER_EXTRA = "storedModifiedTitleMarker"
internal const val PROVISIONAL_EXPLICIT_MARKER_EXTRA = "provisionalExplicitMarker"
private val controllerTitleDecisionKeys = listOf(
    "isTitleModified", STORED_MODIFIED_TITLE_MARKER_EXTRA, PROVISIONAL_EXPLICIT_MARKER_EXTRA,
)

internal enum class CommittedExplicitMarker { Unmarked, Explicit, ManuallyCleared }

internal fun String.isExplicitPlaybackTitle(): Boolean =
    startsWith(EXPLICIT_PREFIX, ignoreCase = true) || hasExplicitPrefix()

internal fun String.committedExplicitMarker(): CommittedExplicitMarker? = when {
    isExplicitPlaybackTitle() -> CommittedExplicitMarker.Explicit
    hasExplicitClearPrefix() -> CommittedExplicitMarker.ManuallyCleared
    isNotBlank() -> CommittedExplicitMarker.Unmarked
    else -> null
}

internal fun Bundle.setStoredModifiedTitleMarker(title: String) {
    putString(STORED_MODIFIED_TITLE_MARKER_EXTRA, title.modifiedTitleMarker())
}

internal fun Bundle.sameStoredModifiedTitleMarker(other: Bundle?): Boolean =
    getString(STORED_MODIFIED_TITLE_MARKER_EXTRA) == other?.getString(STORED_MODIFIED_TITLE_MARKER_EXTRA)

internal fun MediaItem.withoutControllerTitleDecisions(): MediaItem {
    val extras = mediaMetadata.extras ?: return this
    if (controllerTitleDecisionKeys.none(extras::containsKey)) return this
    val sanitized = Bundle(extras).apply { controllerTitleDecisionKeys.forEach { remove(it) } }
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(sanitized).build()).build()
}

internal fun MediaItem.storedPlaybackTitle(displayTitle: String): String {
    val extras = mediaMetadata.extras
    val fallback = if (isExplicit) EXPLICIT_PREFIX else ""
    val untrustedTitle = displayTitle.withoutUntrustedExplicitClearPrefix()
    if (extras?.getBoolean("isTitleModified") != true) {
        return fallback + untrustedTitle
    }
    val marker = extras.getString(STORED_MODIFIED_TITLE_MARKER_EXTRA) ?: fallback
    return encodeModifiedSongTitle(
        when (marker) {
            "", EXPLICIT_PREFIX -> marker
            else -> fallback
        },
        untrustedTitle,
    )
}

internal fun Bundle.setProvisionalExplicitMarker(explicit: Boolean?) {
    putInt(PROVISIONAL_EXPLICIT_MARKER_EXTRA, when (explicit) {
        true -> 1
        false -> 0
        null -> -1
    })
}

internal fun MediaItem.provisionalExplicitMarker(): Boolean? {
    val extras = mediaMetadata.extras
    if (mediaMetadata.title?.toString()?.isExplicitPlaybackTitle() == true) return true
    if (extras?.containsKey(PROVISIONAL_EXPLICIT_MARKER_EXTRA) == true) {
        val source = extras.getInt(PROVISIONAL_EXPLICIT_MARKER_EXTRA, -1)
        // A projected manual tag also sets the public flag. Keep the underlying source value in that case.
        if (source == 1 || isExplicit && extras.getString(STORED_MODIFIED_TITLE_MARKER_EXTRA) != EXPLICIT_PREFIX) return true
        return when (source) {
            0 -> false
            else -> null
        }
    }
    return when {
        isExplicit -> true
        extras?.containsKey(EXPLICIT_BUNDLE_TAG) == true -> false
        else -> null
    }
}

internal fun isExplicitForPlayback(committed: CommittedExplicitMarker?, item: MediaItem?): Boolean? =
    resolveExplicitMarker(committed) { item?.provisionalExplicitMarker() }

internal inline fun resolveExplicitMarker(committed: CommittedExplicitMarker?, provisional: () -> Boolean?): Boolean? =
    when (committed) {
        CommittedExplicitMarker.ManuallyCleared -> false
        CommittedExplicitMarker.Explicit -> true
        CommittedExplicitMarker.Unmarked -> provisional() ?: false
        null -> provisional()
    }

internal suspend fun readCommittedPlaybackMarkers(songIds: Collection<String>): Map<String, CommittedExplicitMarker> =
    buildMap {
        for (ids in songIds.distinct().chunked(900)) {
            for (song in Database.songTable.findByIdsDirect(ids)) {
                song.title.committedExplicitMarker()?.let { put(song.id, it) }
            }
        }
    }

internal suspend fun publishWithCommittedPlaybackMarkers(
    songIds: Collection<String>,
    publish: (Map<String, CommittedExplicitMarker>) -> Boolean,
): Boolean {
    val request = currentCoroutineContext()
    return Database.awaitWriteBatch {
        val markers = readCommittedPlaybackMarkers(songIds)
        // Keep publication ordered with manual Room edits while the player stays on Main.
        withContext(NzikDispatchers.UI) {
            request.ensureActive()
            publish(markers)
        }
    }
}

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

internal fun String.isCanonicalRemotePlaybackKey(): Boolean = canonicalRemoteId.matches(this)

/** Identifies playback sources that consult the committed parental marker. */
@UnstableApi
internal fun MediaItem.playbackPolicyKey(): String? {
    val source = localConfiguration ?: return null
    return canonicalLocalPlaybackKey() ?: source.customCacheKey?.takeIf {
        it.isCanonicalRemotePlaybackKey() && source.uri.toString() == it
    }
}

@UnstableApi
internal fun MediaItem.playbackExplicitMarker(committed: Map<String, CommittedExplicitMarker>): Boolean? {
    val key = playbackPolicyKey() ?: return null
    return isExplicitForPlayback(committed[key], this)
}

@UnstableApi
internal fun MediaItem.blocksPreparedPlayback(
    committed: Map<String, CommittedExplicitMarker>,
    preparedWithPolicy: Boolean,
): Boolean =
    playbackPolicyKey() != null && playbackExplicitMarker(committed) ?: !preparedWithPolicy

internal fun Throwable.isExplicitPlaybackRefusal(): Boolean =
    generateSequence(this) { it.cause }.take(16).any { it is ExplicitContentException }

/** Reloads affected buffers while preserving the player's selected item and position. */
@UnstableApi
internal fun ExoPlayer.refreshPlaybackPolicy(
    enabled: Boolean,
    changedMarkers: Set<String>? = null,
    committed: Map<String, CommittedExplicitMarker> = emptyMap(),
): Boolean {
    val item = currentMediaItem
    val currentKey = item?.playbackPolicyKey()
    val affectsCurrent = currentKey != null && (changedMarkers == null || currentKey in changedMarkers)
    val explicit = item?.playbackExplicitMarker(committed)
    val error = playerError
    if (affectsCurrent && error?.isExplicitPlaybackRefusal() == true &&
        (!enabled || explicit == false)
    ) {
        if (playWhenReady) playWhenReady = false
        prepare()
        return true
    }

    var refreshedRepeat = false
    if (affectsCurrent && explicit != false && error == null &&
        (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)
    ) {
        if (restartCurrentBuffer(enabled, explicit)) return true
        refreshedRepeat = refreshRepeatedWindow()
    }

    return refreshPendingPlaybackSources { pending ->
        pending.isAffectedByPlaybackPolicy(changedMarkers, committed)
    } || refreshedRepeat
}

@UnstableApi
private fun ExoPlayer.restartCurrentBuffer(enabled: Boolean, explicit: Boolean?): Boolean {
    if (enabled && explicit == true || !isPlaying) {
        if (enabled && explicit == true && playWhenReady) pause()
        // Media3 stop releases periods without changing the selection, position or play intent.
        stop()
        prepare()
        return true
    }
    return false
}

@UnstableApi
private fun ExoPlayer.refreshRepeatedWindow(): Boolean {
    val mode = repeatMode
    if (mode != Player.REPEAT_MODE_OFF &&
        currentTimeline.getNextWindowIndex(currentMediaItemIndex, mode, shuffleModeEnabled) == currentMediaItemIndex
    ) {
        // Changing the next window drops an already buffered second period of this window.
        repeatMode = Player.REPEAT_MODE_OFF
        repeatMode = mode
        return true
    }
    return false
}

@UnstableApi
internal fun MediaItem.isAffectedByPlaybackPolicy(
    changedMarkers: Set<String>?,
    committed: Map<String, CommittedExplicitMarker>,
): Boolean {
    val key = playbackPolicyKey() ?: return false
    return if (changedMarkers != null) key in changedMarkers else playbackExplicitMarker(committed) != false
}

/** Recreates upcoming sources that could have opened under the previous policy. */
@UnstableApi
internal fun ExoPlayer.refreshPendingPlaybackSources(affected: (MediaItem) -> Boolean = { it.playbackPolicyKey() != null }): Boolean {
    if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) return false
    val ranges = currentTimeline.pendingPlaybackRanges(currentMediaItemIndex, repeatMode, shuffleModeEnabled, affected)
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
private fun Timeline.pendingPlaybackRanges(
    currentIndex: Int,
    repeatMode: Int,
    shuffle: Boolean,
    affected: (MediaItem) -> Boolean,
): List<IntRange> {
    if (currentIndex !in 0 until windowCount || repeatMode == Player.REPEAT_MODE_ONE) return emptyList()
    val window = Timeline.Window()
    val indices = mutableListOf<Int>()
    var index = getNextWindowIndex(currentIndex, repeatMode, shuffle)
    while (index != C.INDEX_UNSET && index != currentIndex) {
        getWindow(index, window)
        if (affected(window.mediaItem)) indices.add(index)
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
