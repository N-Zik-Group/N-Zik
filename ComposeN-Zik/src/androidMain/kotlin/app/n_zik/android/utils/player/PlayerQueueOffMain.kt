package app.n_zik.android.utils.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.appContext
import timber.log.Timber
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.listentogether.ListenTogetherGuestGuardPlayer
import app.n_zik.android.listentogether.listenTogetherGuestLock
import app.n_zik.android.utils.addNext
import app.n_zik.android.utils.excludeMediaItems
import app.n_zik.android.utils.cleaned
import app.n_zik.android.utils.launchForcePlayAtIndex
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

@UnstableApi
suspend fun Player.addNextOffMain(mediaItems: List<MediaItem>, context: Context, feedback: Boolean = true): Boolean =
    queueMediaItemsOffMain(mediaItems, context, playNext = true, feedback = feedback) { this }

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
    val applied = if (playNext) {
        player.addNext(filteredMediaItems, context = null)
        true
    } else player.enqueueFilteredAndAwait(filteredMediaItems, currentPlayer)
    if (feedback) reportQueueEdit(applied, playNext)
    applied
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

@UnstableApi
internal suspend fun Player.enqueueFilteredAndAwait(items: List<MediaItem>, currentPlayer: () -> Player?): Boolean {
    if (playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED) {
        addMediaItems(mediaItemCount, items.map(MediaItem::cleaned))
        return true
    }
    val applied = CompletableDeferred<Boolean>()
    val publication = launchForcePlayAtIndex(
        items, 0,
        canApplyQueue = { currentPlayer() === this && !listenTogetherGuestLock.value },
        onQueueApplied = { applied.complete(true) },
    ) ?: return false
    publication.invokeOnCompletion { applied.complete(false) }
    return try {
        applied.await()
    } catch (cancelled: CancellationException) {
        publication.cancel()
        throw cancelled
    }
}

@UnstableApi
internal fun Player?.playNextFromSwipe(item: MediaItem) {
    if (listenTogetherGuestLock.value) {
        ListenTogetherGuestGuardPlayer.reportUiBlockedOp(appContext())
        return
    }
    val applied = if (this == null) false else runCatching { addNext(item) }
        .onFailure { Timber.tag("SwipePlayNext").e(it, "Could not queue item") }.isSuccess
    reportQueueEdit(applied, playNext = true)
}

internal fun reportQueueEdit(applied: Boolean, playNext: Boolean) {
    if (!applied) Toaster.e(R.string.common_error_title)
    else Toaster.s(if (playNext) R.string.player_queue_added_next_message else R.string.player_queue_added_message)
}
