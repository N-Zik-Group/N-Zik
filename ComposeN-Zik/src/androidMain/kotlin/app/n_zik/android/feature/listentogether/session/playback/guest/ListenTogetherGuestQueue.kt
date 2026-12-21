// Ported from Metrolist (GPL-3.0, https://github.com/MetrolistGroup/Metrolist).

package app.n_zik.android.feature.listentogether.session.playback.guest

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActionPayload
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActions
import app.n_zik.android.feature.listentogether.session.transport.RoomState
import app.n_zik.android.feature.listentogether.session.transport.TrackInfo
import app.n_zik.android.feature.listentogether.session.transport.currentTrackOrNull
import app.n_zik.android.feature.listentogether.session.transport.queue

internal fun canonicalPlaybackQueue(
    currentTrack: TrackInfo,
    upcomingQueue: List<TrackInfo>,
): List<TrackInfo> =
    buildList {
        add(currentTrack)
        upcomingQueue
            .asSequence()
            .filter { it.id != currentTrack.id }
            .distinctBy { it.id }
            .forEach(::add)
    }

internal fun <T> upcomingQueueItems(
    queue: List<T>,
    currentIndex: Int,
): List<T> = if (currentIndex in queue.indices) queue.drop(currentIndex + 1) else emptyList()

internal class ListenTogetherGuestQueue(
    private val scope: CoroutineScope,
    private val tag: String,
) {
    private var queueSyncGeneration = 0
    private var queueMutationJob: Job? = null

    fun applyGuestQueueAction(
        action: PlaybackActionPayload,
        trackInfo: TrackInfo?,
        trackId: String?,
        applyCanonicalUpcomingQueue: (List<TrackInfo>) -> Unit,
    ) {
        when (action.action) {
        PlaybackActions.QUEUE_ADD -> {
            val track = trackInfo
            if (action.revision > 0L) {
                applyCanonicalUpcomingQueue(action.queue.orEmpty())
            } else if (track == null) {
                Timber.tag(tag).w("QUEUE_ADD missing trackInfo")
            } else {
                Timber.tag(tag).d("Guest: QUEUE_ADD ${track.title}, insertNext=${action.insertNext == true}")
                addLegacy(track, action.insertNext == true)
            }
        }

        PlaybackActions.QUEUE_REMOVE -> {
            val removeId = trackId
            if (action.revision > 0L) {
                applyCanonicalUpcomingQueue(action.queue.orEmpty())
            } else if (removeId.isNullOrEmpty()) {
                Timber.tag(tag).w("QUEUE_REMOVE missing trackId")
            } else {
                removeLegacy(removeId)
            }
        }

        PlaybackActions.QUEUE_CLEAR -> {
            if (action.revision > 0L) {
                applyCanonicalUpcomingQueue(action.queue.orEmpty())
            } else {
                clearLegacy()
            }
        }
        }
    }

    fun invalidate() {
        queueSyncGeneration++
        queueMutationJob?.cancel()
        queueMutationJob = null
    }

    private fun enqueueQueueMutation(
        generation: Int,
        mutation: suspend () -> Unit,
    ) {
        val previous = queueMutationJob
        queueMutationJob =
            scope.launch {
                previous?.join()
                if (generation != queueSyncGeneration) return@launch
                mutation()
            }
    }

    @UnstableApi
    fun applyCanonicalUpcomingQueue(
        queue: List<TrackInfo>,
        roomState: StateFlow<RoomState?>,
        localTrackId: () -> String?,
        onCurrentTrackMismatch: (RoomState, TrackInfo) -> Unit,
    ) {
        invalidate()
        val player = ListenTogetherPlayerBridge.player ?: return

        val state = roomState.value
        val currentTrack = state?.currentTrackOrNull
        if (currentTrack != null && localTrackId() != currentTrack.id) {
            onCurrentTrackMismatch(state, currentTrack)
            return
        }

        replaceUpcoming(player, currentTrack, queue)
    }

    @UnstableApi
    private fun replaceUpcoming(
        player: Player,
        currentTrack: TrackInfo?,
        queue: List<TrackInfo>,
    ) {
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex < 0) return
        val mediaItems =
            currentTrack
                ?.let { canonicalPlaybackQueue(it, queue).drop(1) }
                .orEmpty()
                .asSequence()
                .map { ListenTogetherPlayerBridge.trackToMediaItem(it) }
                .toList()

        ListenTogetherPlayerBridge.allowInternalSync = true
        try {
            player.shuffleModeEnabled = false
            if (player.mediaItemCount > currentIndex + 1) {
                player.removeMediaItems(currentIndex + 1, player.mediaItemCount)
            }
            if (mediaItems.isNotEmpty()) {
                player.addMediaItems(currentIndex + 1, mediaItems)
            }
        } finally {
            ListenTogetherPlayerBridge.allowInternalSync = false
        }
    }

    @UnstableApi
    fun replaceLegacy(
        queue: List<TrackInfo>,
        localTrackId: () -> String?,
        roomState: StateFlow<RoomState?>,
    ) {
        val p = ListenTogetherPlayerBridge.player ?: return

        val mediaItems =
            queue.map { track ->
                ListenTogetherPlayerBridge.trackToMediaItem(track)
            }

        val currentId = localTrackId()
        var newIndex = -1
        if (currentId != null) {
            newIndex = mediaItems.indexOfFirst { it.mediaId == currentId }
        }

        val currentPos = p.currentPosition
        val wasPlaying = p.isPlaying

        ListenTogetherPlayerBridge.allowInternalSync = true
        try {
            if (newIndex != -1) {
                p.setMediaItems(mediaItems, newIndex, currentPos)
            } else {
                val hostCurrentId = roomState.value?.currentTrackOrNull?.id
                val hostIdx =
                    if (hostCurrentId != null) {
                        mediaItems.indexOfFirst { it.mediaId == hostCurrentId }
                    } else {
                        -1
                    }
                val hostPos = roomState.value?.position?.coerceAtLeast(0L) ?: 0L
                if (hostIdx >= 0) {
                    Timber
                        .tag(tag)
                        .d("SYNC_QUEUE: aligning to host current index=$hostIdx from room state")
                    p.setMediaItems(mediaItems, hostIdx, hostPos)
                } else {
                    Timber
                        .tag(tag)
                        .w("SYNC_QUEUE: host current track not in queue; defaulting to start")
                    p.setMediaItems(mediaItems, 0, 0L)
                }
            }
        } finally {
            ListenTogetherPlayerBridge.allowInternalSync = false
        }

        if (wasPlaying && !p.isPlaying) {
            ListenTogetherPlayerBridge.play()
        }
    }

    @UnstableApi
    fun addLegacy(track: TrackInfo, insertNext: Boolean) {
        val actionQueueGeneration = queueSyncGeneration
        enqueueQueueMutation(actionQueueGeneration) {
            if (queueSyncGeneration != actionQueueGeneration) return@enqueueQueueMutation
            // Host metadata lets stream resolution stay lazy.
            val mediaItem = ListenTogetherPlayerBridge.trackToMediaItem(track)
            val p = ListenTogetherPlayerBridge.player
            if (p == null) return@enqueueQueueMutation
            ListenTogetherPlayerBridge.allowInternalSync = true
            try {
                if (insertNext) {
                    p.addMediaItems(p.currentMediaItemIndex + 1, listOf(mediaItem))
                } else {
                    p.addMediaItem(mediaItem)
                }
            } finally {
                ListenTogetherPlayerBridge.allowInternalSync = false
            }
        }
    }

    @UnstableApi
    fun removeLegacy(removeId: String) {
        val actionQueueGeneration = queueSyncGeneration
        enqueueQueueMutation(actionQueueGeneration) {
            if (queueSyncGeneration != actionQueueGeneration) return@enqueueQueueMutation
            val p = ListenTogetherPlayerBridge.player ?: return@enqueueQueueMutation
            val startIndex = p.currentMediaItemIndex + 1
            var removeIndex = -1
            val total = p.mediaItemCount
            for (i in startIndex until total) {
                val id = p.getMediaItemAt(i).mediaId
                if (id == removeId || id.split("/").lastOrNull() == removeId) {
                    removeIndex = i
                    break
                }
            }
            if (removeIndex >= 0) {
                Timber.tag(tag).d("Guest: QUEUE_REMOVE index=$removeIndex id=$removeId")
                p.removeMediaItem(removeIndex)
            } else {
                Timber.tag(tag).w("QUEUE_REMOVE id not found in queue: $removeId")
            }
        }
    }

    @UnstableApi
    fun clearLegacy() {
        val actionQueueGeneration = queueSyncGeneration
        enqueueQueueMutation(actionQueueGeneration) {
            if (queueSyncGeneration != actionQueueGeneration) return@enqueueQueueMutation
            val p = ListenTogetherPlayerBridge.player ?: return@enqueueQueueMutation
            val currentIndex = p.currentMediaItemIndex
            val count = p.mediaItemCount
            if (currentIndex !in 0 until count) return@enqueueQueueMutation
            val itemsAfter = count - (currentIndex + 1)
            if (itemsAfter > 0) {
                Timber.tag(tag).d("Guest: QUEUE_CLEAR removing $itemsAfter items after current")
                p.removeMediaItems(currentIndex + 1, count)
            }
        }
    }
}
