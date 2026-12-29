package app.n_zik.android.playback.controls

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.cleaned
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.design.toast.ToastRelay
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock

/** Filters the selection before inserting it after the current track. */
@UnstableApi
suspend fun Player.addNextOffMain(mediaItems: List<MediaItem>, context: Context, feedback: Boolean = true): Boolean =
    queueMediaItemsOffMain(mediaItems, context, playNext = true, feedback = feedback) { this }

/** Filters the selection before appending or starting a new queue. */
@UnstableApi
suspend fun Player.enqueueOffMain(mediaItems: List<MediaItem>, context: Context, feedback: Boolean = true): Boolean =
    queueMediaItemsOffMain(mediaItems, context, playNext = false, feedback = feedback) { this }

/** Filters off the caller thread, then resolves the current player immediately before the queue edit. */
@UnstableApi
internal suspend fun queueMediaItemsOffMain(
    mediaItems: List<MediaItem>,
    context: Context,
    playNext: Boolean,
    feedback: Boolean = true,
    currentPlayer: () -> Player?,
): Boolean = withFilteredQueueItems(mediaItems, context, currentPlayer) { player, filteredMediaItems ->
    val edit = if (playNext) {
        player.addNext(filteredMediaItems, context = null)
        QueueEditResult(filteredMediaItems)
    } else player.enqueueFilteredAndAwait(filteredMediaItems, currentPlayer)
    if (feedback) reportQueueEdit(playNext, edit)
    edit != null
}

internal data class QueueEditResult(val count: Int, val singleItem: MediaItem?) {
    constructor(items: List<MediaItem>) : this(items.size, items.singleOrNull())
}

internal suspend fun withFilteredQueueItems(
    mediaItems: List<MediaItem>,
    context: Context,
    currentPlayer: () -> Player?,
    applyEdit: suspend (Player, List<MediaItem>) -> Boolean,
): Boolean {
    if (mediaItems.isEmpty()) return false
    val filterReceiver = currentPlayer() ?: return false
    val filteredMediaItems = withContext(NzikDispatchers.DATA) {
        filterReceiver.excludeMediaItems(mediaItems, context, reportAllExcluded = true)
    }
    if (filteredMediaItems.isEmpty()) return false
    if (listenTogetherGuestLock.value) {
        ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
        return false
    }
    val player = currentPlayer() ?: return false
    return applyEdit(player, filteredMediaItems)
}

/** Keep the first occurrence of each cleaned identity, including a duplicate selection. */
internal inline fun preparePlaybackQueue(
    items: List<MediaItem>,
    selected: Int,
    clean: (MediaItem) -> MediaItem = MediaItem::cleaned,
): Pair<List<MediaItem>, Int> {
    val unique = ArrayList<MediaItem>(items.size)
    val ids = HashSet<String>()
    var index = -1
    items.forEachIndexed { position, original ->
        val item = clean(original)
        if (ids.add(item.mediaId)) {
            if (position == selected) index = unique.size
            unique.add(item)
        } else if (position == selected) {
            index = unique.indexOfFirst { it.mediaId == item.mediaId }
        }
    }
    return unique to index
}

@UnstableApi
internal suspend fun Player.enqueueFilteredAndAwait(items: List<MediaItem>, currentPlayer: () -> Player?): QueueEditResult? {
    val state = playbackState
    if (state != Player.STATE_IDLE && state != Player.STATE_ENDED) {
        addMediaItems(mediaItemCount, items.map(MediaItem::cleaned))
        return QueueEditResult(items)
    }
    val applied = CompletableDeferred<QueueEditResult?>()
    val publication = launchForcePlayAtIndex(
        items, 0,
        canApplyQueue = { currentPlayer() === this && !listenTogetherGuestLock.value },
        onQueueApplied = {
            val count = mediaItemCount
            applied.complete(QueueEditResult(count, if (count == 1) getMediaItemAt(0) else null))
        },
    ) ?: return null
    publication.invokeOnCompletion { applied.complete(null) }
    return try {
        applied.await()
    } catch (cancelled: CancellationException) {
        publication.cancel()
        throw cancelled
    }
}

@UnstableApi
internal fun Player?.playNextFromSwipe(item: MediaItem) = queueItemFromSwipe(item, playNext = true)

@UnstableApi
internal fun Player?.enqueueFromSwipe(item: MediaItem, context: Context? = null) =
    queueItemFromSwipe(item, playNext = false, context = context)

@UnstableApi
private fun Player?.queueItemFromSwipe(item: MediaItem, playNext: Boolean, context: Context? = null) {
    if (listenTogetherGuestLock.value) {
        ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context ?: appContext())
        return
    }
    if (this == null) {
        reportQueueEdit(playNext)
        return
    }
    if (context != null && excludeMediaItem(item, context)) return
    val edit = runCatching {
        if (playNext) addNext(item) else enqueue(item)
        QueueEditResult(1, item)
    }.onFailure { Timber.tag("SwipeQueueEdit").e(it, "Could not queue item") }.getOrNull()
    reportQueueEdit(playNext, edit)
}

internal fun reportQueueEdit(playNext: Boolean, edit: QueueEditResult? = null) {
    if (edit == null || edit.count <= 0) {
        Toaster.e(R.string.common_error_title)
        return
    }
    val legacy = if (playNext) R.string.player_queue_added_next_message else R.string.player_queue_added_message
    val title = edit.singleItem?.mediaMetadata?.title?.toString()?.let(::cleanPrefix)?.trim()
    when {
        !title.isNullOrEmpty() -> ToastRelay.successWithResourceIdentity(
            if (playNext) R.string.player_queue_added_next_title_format else R.string.player_queue_added_title_format,
            legacy, title,
        )
        edit.count > 1 -> ToastRelay.successWithPlural(
            if (playNext) R.plurals.player_queue_added_next_track_count else R.plurals.player_queue_added_track_count,
            legacy, edit.count, relayCount = false,
        )
        else -> Toaster.s(legacy)
    }
}
