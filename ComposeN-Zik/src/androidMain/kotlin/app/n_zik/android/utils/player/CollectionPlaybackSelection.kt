package app.n_zik.android.utils.player

import java.util.UUID
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.core.profiles.boundProcessStorageIdentity
import app.n_zik.android.core.profiles.getActiveProfile
import app.n_zik.android.core.settings.getEnum
import app.n_zik.android.core.settings.maxSongsInQueueKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.enums.library.MaxSongs
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.metadata.beginImmediateQueueSelection
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.player.forcePlay
import app.n_zik.android.utils.media.cleaned
import app.n_zik.innertube.Innertube

private const val COLLECTION_SELECTION_TOKEN = "app.n_zik.collectionSelectionToken"

// UI thread only. A fast cache hit may start playback before the collection is ready.
private val pendingCollections = mutableMapOf<String, CompletableDeferred<Unit>>()

internal suspend fun Player.awaitCollectionSelection(): Boolean {
    val selected = currentMediaItem ?: return false
    val token = selected.requestMetadata.extras?.getString(COLLECTION_SELECTION_TOKEN) ?: return true
    pendingCollections[token]?.await()
    return currentMediaItem?.requestMetadata?.extras?.getString(COLLECTION_SELECTION_TOKEN) == token
}

internal data class CollectionQueueRemainder(val before: List<MediaItem>, val after: List<MediaItem>)

internal fun collectionQueueRemainder(
    items: List<MediaItem>,
    selectedId: String,
    maxQueueSize: Int?,
): CollectionQueueRemainder {
    val unique = items.distinctBy(MediaItem::mediaId)
    return positionedQueueRemainder(unique, unique.indexOfFirst { it.mediaId == selectedId }, maxQueueSize)
}

internal fun positionedQueueRemainder(
    rows: List<MediaItem>,
    selected: Int,
    maxQueueSize: Int?,
): CollectionQueueRemainder {
    if (selected !in rows.indices) return CollectionQueueRemainder(emptyList(), emptyList())
    val size = maxQueueSize?.coerceIn(1, rows.size) ?: rows.size
    val first = minOf(selected, rows.size - size)
    return CollectionQueueRemainder(
        rows.subList(first, selected),
        rows.subList(selected + 1, first + size),
    )
}

@UnstableApi
internal fun <T> CoroutineScope.launchMobileCollectionPlayback(
    context: Context,
    currentBinder: () -> PlayerServiceModern.Binder?,
    items: List<T>,
    selectedIndex: Int,
    toMediaItem: (T) -> MediaItem,
    queueOrder: (List<MediaItem>, Int) -> List<MediaItem> = { rows, _ -> rows },
) {
    val selected = items.getOrNull(selectedIndex) ?: return
    launchMobileCollectionPlayback(context, currentBinder, toMediaItem(selected)) {
        queueOrder(items.map(toMediaItem), selectedIndex)
    }
}

@UnstableApi
internal fun CoroutineScope.launchMobileCollectionPlayback(
    context: Context,
    currentBinder: () -> PlayerServiceModern.Binder?,
    selected: MediaItem,
    remainder: suspend () -> List<MediaItem>,
) {
    val binder = currentBinder() ?: return
    val profile = getActiveProfile(context)
    val owner = boundProcessStorageIdentity()
    val generation = Innertube.browseSessionGeneration.value
    val player = binder.player
    val limit = context.preferences.getEnum(maxSongsInQueueKey, MaxSongs.Unlimited)
        .takeUnless { it == MaxSongs.Unlimited }?.toInt()
    val canApply = {
        currentBinder() === binder && binder.player === player &&
            getActiveProfile(context) == profile && boundProcessStorageIdentity() == owner &&
            Innertube.browseSessionGeneration.value == generation
    }
    launch(NzikDispatchers.UI.immediate) {
        if (!canApply()) return@launch
        binder.stopRadio()
        player.playCollectionSelection(selected, limit, canApply, remainder)
    }
}

/** Starts the chosen item on UI before preparing the rest of the queue. */
@UnstableApi
internal suspend fun Player.playCollectionSelection(
    selected: MediaItem,
    maxQueueSize: Int?,
    canApply: () -> Boolean,
    remainder: suspend () -> List<MediaItem>,
) = playPreparedCollection(selected, canApply) { startedId ->
    collectionQueueRemainder(remainder().map(MediaItem::cleaned), startedId, maxQueueSize)
}

@UnstableApi
internal suspend fun Player.playPreparedCollection(
    selected: MediaItem,
    canApply: () -> Boolean,
    prepareQueue: suspend (String) -> CollectionQueueRemainder,
) {
    if (!canApply()) return
    val ownsSelection = beginImmediateQueueSelection(this)
    if (!ownsSelection()) return
    // Metadata projections rebuild the item but preserve its original request.
    val token = UUID.randomUUID().toString()
    val extras = Bundle(selected.requestMetadata.extras ?: Bundle()).apply {
        putString(COLLECTION_SELECTION_TOKEN, token)
    }
    val request = selected.requestMetadata.buildUpon().setExtras(extras).build()
    pendingCollections[token] = CompletableDeferred()
    try {
        forcePlay(selected.buildUpon().setRequestMetadata(request).build())
        val started = currentMediaItem ?: return
        if (started.requestMetadata.extras?.getString(COLLECTION_SELECTION_TOKEN) != token) return
        val queue = withContext(NzikDispatchers.MEDIA) {
            prepareQueue(started.mediaId)
        }
        if (!canApply() || !ownsSelection() || mediaItemCount != 1) return
        val current = currentMediaItem ?: return
        if (current.mediaId != started.mediaId ||
            current.requestMetadata.extras?.getString(COLLECTION_SELECTION_TOKEN) != token
        ) return
        if (queue.before.isNotEmpty()) addMediaItems(0, queue.before)
        if (queue.after.isNotEmpty()) addMediaItems(queue.after)
    } finally {
        pendingCollections.remove(token)?.complete(Unit)
    }
}
