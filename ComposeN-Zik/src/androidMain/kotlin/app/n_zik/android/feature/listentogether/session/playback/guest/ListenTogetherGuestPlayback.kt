// Ported from Metrolist (GPL-3.0, https://github.com/MetrolistGroup/Metrolist).

package app.n_zik.android.feature.listentogether.session.playback.guest

import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActionPayload
import app.n_zik.android.feature.listentogether.session.transport.RoomState
import app.n_zik.android.feature.listentogether.session.transport.SyncStatePayload
import app.n_zik.android.feature.listentogether.session.transport.TrackInfo
import app.n_zik.android.feature.listentogether.session.transport.copy
import app.n_zik.android.feature.listentogether.session.transport.currentTrackOrNull
import app.n_zik.android.feature.listentogether.session.playback.sync.ListenTogetherDriftCorrection
import app.n_zik.android.feature.listentogether.session.playback.sync.ListenTogetherPlaybackActions
import app.n_zik.android.feature.listentogether.session.playback.sync.SOFT_SYNC_THRESHOLD_MS
import app.n_zik.android.feature.listentogether.session.playback.buffering.pendingBufferSnapshot
import app.n_zik.android.feature.listentogether.session.playback.sync.toPlaybackAction
import app.n_zik.android.feature.listentogether.session.transport.queue

private const val TAG = "ListenTogetherManager"

/** Local player track id (video-id normalized), or null when nothing is loaded. */
internal fun listenTogetherLocalTrackId(): String? =
    ListenTogetherPlayerBridge.player?.currentMediaItem?.mediaId
        ?.let { id -> id.split("/").lastOrNull() ?: id }

internal class ListenTogetherGuestPlayback(
    private val scope: CoroutineScope,
    private val client: ListenTogetherClient,
    private val roomState: StateFlow<RoomState?>,
    syncHostVolumeEnabled: StateFlow<Boolean>,
) {
    @Volatile
    var isSyncing = false
        private set

    /** Only a guest action or room exit can release a local pause, even across host skips. */
    @Volatile
    var guestLocalPause = false
        private set

    var bufferingTrackId: String? = null
        private set

    private var activeSyncJob: Job? = null
    private val driftCorrection = ListenTogetherDriftCorrection(
        scope = scope,
        client = client,
        isHost = { client.isHost },
        localTrackId = ::listenTogetherLocalTrackId,
    )

    private var lastAppliedRevision = 0L
    private val guestQueue = ListenTogetherGuestQueue(scope, TAG)
    private var applyNextHostSnapshot = false

    // Used to prevent old coroutines from overwriting newer track loads
    private var currentTrackGeneration: Int = 0

    private var pendingSyncState: SyncStatePayload? = null

    private var bufferCompleteReceivedForTrack: String? = null

    private val playbackActions = ListenTogetherPlaybackActions(
        client = client,
        roomState = roomState,
        syncHostVolumeEnabled = syncHostVolumeEnabled,
        guestPlayback = this,
        guestQueue = guestQueue,
        driftCorrection = driftCorrection,
    )

    fun clearLocalPause() {
        guestLocalPause = false
    }

    fun cancelDriftCorrection() = driftCorrection.cancel()

    fun resetBuffering() {
        bufferingTrackId = null
        isSyncing = false
        bufferCompleteReceivedForTrack = null
    }

    fun resetRoomSync() {
        lastAppliedRevision = 0L
        applyNextHostSnapshot = false
        guestQueue.invalidate()
        ++currentTrackGeneration // Increment to invalidate any pending track-change coroutines
    }

    fun onBufferComplete(trackId: String) {
        if (!client.isHost && bufferingTrackId == trackId) {
            bufferCompleteReceivedForTrack = trackId
            applyPendingSyncIfReady()
        }
    }

    fun onSyncStateReceived(state: SyncStatePayload) {
        if (!client.isHost || applyNextHostSnapshot) {
            val forceFullState = applyNextHostSnapshot
            applyNextHostSnapshot = false
            handleSyncState(state, forceFullState)
        }
    }

    @UnstableApi
    fun handlePlaybackSync(action: PlaybackActionPayload) = playbackActions.handlePlaybackSync(action)

    fun acceptRevision(revision: Long, source: String): Boolean {
        if (revision > 0L && revision < lastAppliedRevision) {
            Timber.tag(TAG).d("Ignoring stale $source revision $revision < $lastAppliedRevision")
            return false
        }
        lastAppliedRevision = maxOf(lastAppliedRevision, revision)
        return true
    }

    fun beginSync() {
        isSyncing = true
    }

    fun finishSyncAfterFeedbackDelay() {
        scope.launch {
            delay(200)
            isSyncing = false
        }
    }

    fun abandonBufferedTrack() {
        pendingSyncState = null
        bufferCompleteReceivedForTrack = null
        bufferingTrackId = null
    }

    fun storePendingAction(
        isPlaying: () -> Boolean,
        position: Long,
        serverTime: Long?,
        revision: Long,
        preservePendingPlaying: Boolean = false,
    ) {
        pendingSyncState = pendingBufferSnapshot(
            previous = pendingSyncState,
            currentTrack = { roomState.value?.currentTrackOrNull },
            isPlaying = isPlaying(),
            position = position,
            serverTime = serverTime,
            revision = revision,
            preservePendingPlaying = preservePendingPlaying,
        )
    }

    fun cancelActiveSync() {
        activeSyncJob?.cancel()
    }

    fun clearBufferedQueueSync() {
        cancelActiveSync()
        pendingSyncState = null
        bufferingTrackId = null
        bufferCompleteReceivedForTrack = null
    }

    fun loadLegacyTrack(track: TrackInfo) {
        bufferingTrackId = track.id
        syncToTrack(track, false, 0)
    }

    fun applyPendingSyncIfReady() {
        val pending = pendingSyncState ?: return
        val pendingTrackId = pending.currentTrackOrNull?.id ?: bufferingTrackId ?: return
        val completeForTrack = bufferCompleteReceivedForTrack

        if (completeForTrack != pendingTrackId) return

        val player = ListenTogetherPlayerBridge.player ?: return

        Timber.tag(TAG).d("Applying pending sync: track=$pendingTrackId, pos=${pending.position}, play=${pending.isPlaying}")
        isSyncing = true

        val targetPos =
            client.positionAtServerTime(
                pending.position,
                pending.lastUpdate.takeIf { it > 0L },
                pending.isPlaying,
            )
        val posDiff = kotlin.math.abs(player.currentPosition - targetPos)
        // A local guest pause that landed after the pending state was captured (during the
        // buffer wait) must not be resurrected by the stale host isPlaying — the local pause
        // survives the buffer completion (audit finding, spec-listen-together-guest-lock-hardening).
        val willPlay = pending.isPlaying && !guestLocalPause

        if (posDiff > SOFT_SYNC_THRESHOLD_MS) {
            Timber
                .tag(
                    TAG,
                ).d("Applying pending sync: seeking ${player.currentPosition} -> $targetPos (diff ${posDiff}ms)")
            ListenTogetherPlayerBridge.seekTo(targetPos)
        }

        // Apply play/pause state only if it needs to change
        if (willPlay && !player.playWhenReady) {
            Timber.tag(TAG).d("Applying pending sync: starting playback")
            ListenTogetherPlayerBridge.play()
        } else if (!willPlay && player.playWhenReady) {
            Timber.tag(TAG).d("Applying pending sync: pausing playback")
            ListenTogetherPlayerBridge.pause()
        }
        if (willPlay) {
            driftCorrection.start(pendingTrackId, pending.position, pending.lastUpdate.takeIf { it > 0L })
        } else {
            driftCorrection.cancel()
        }

        finishSyncAfterFeedbackDelay()

        bufferingTrackId = null
        pendingSyncState = null
        bufferCompleteReceivedForTrack = null
    }

    fun applyJoinedRoomState(state: RoomState, bypassBuffer: Boolean) {
        lastAppliedRevision = state.revision
        applyPlaybackState(
            currentTrack = state.currentTrackOrNull,
            isPlaying = state.isPlaying,
            position = state.position,
            queue = state.queue,
            effectiveAtServerTime = state.lastUpdate,
            bypassBuffer = bypassBuffer,
        )
        playbackActions.applyHostVolumeIfNeeded(state.volume)
    }

    private fun handleSyncState(
        state: SyncStatePayload,
        forceFullState: Boolean = false,
    ) {
        if (!acceptRevision(state.revision, source = "sync")) return
        val currentTrack = state.currentTrackOrNull
        Timber.tag(TAG).d("handleSyncState: playing=${state.isPlaying}, pos=${state.position}, track=${currentTrack?.id}")
        if (!forceFullState && currentTrack != null && bufferingTrackId == currentTrack.id) {
            // A locally-paused guest must not be resumed by the host's streaming state while
            // the new track is still buffering: the raw host `isPlaying` would otherwise
            // replace the pending state and `applyPendingSyncIfReady` would play once the
            // buffer completes (user report: "il change de buffer pour charger, mais du coup
            // il repart en lecture"). The play/pause decision stays overridden until the
            // guest presses play (spec-listen-together-guest-lock-hardening).
            pendingSyncState = state.copy(isPlaying = state.isPlaying && !guestLocalPause)
            applyPendingSyncIfReady()
            playbackActions.applyHostVolumeIfNeeded(state.volume)
            return
        }
        val localTrackId = listenTogetherLocalTrackId()
        if (!forceFullState && currentTrack != null && localTrackId == currentTrack.id && bufferingTrackId == null) {
            handlePlaybackSync(state.toPlaybackAction(currentTrack.id))
            playbackActions.applyHostVolumeIfNeeded(state.volume)
            return
        }
        applyPlaybackState(
            currentTrack = currentTrack,
            isPlaying = state.isPlaying,
            position = state.position,
            queue = state.queue,
            effectiveAtServerTime = state.lastUpdate,
            bypassBuffer = true, // Manual sync: bypass buffer
        )
        playbackActions.applyHostVolumeIfNeeded(state.volume)
    }

    @UnstableApi
    fun applyPlaybackState(
        currentTrack: TrackInfo?,
        isPlaying: Boolean,
        position: Long,
        queue: List<TrackInfo>?,
        effectiveAtServerTime: Long? = null,
        bypassBuffer: Boolean = false,
    ) {
        guestQueue.invalidate()
        if (ListenTogetherPlayerBridge.player == null) {
            Timber.tag(TAG).w("Cannot apply playback state - no player")
            return
        }
        driftCorrection.cancel()
        // A locally-paused guest (their own pause tap, tracked in [guestLocalPause]) must stay
        // paused even when the server state says the host is playing: the position is still
        // synced, but the guest is never resumed until they press play themselves
        // (spec-listen-together-guest-lock-hardening). The host's real state still drives the
        // position projection below — only the play/pause decision is overridden.
        val effectivePlaying = isPlaying && !guestLocalPause
        val initialPosition = client.positionAtServerTime(position, effectiveAtServerTime, isPlaying)

        Timber
            .tag(
                TAG,
            ).d("Applying playback state: track=${currentTrack?.id}, pos=$position, queue=${queue?.size}, bypassBuffer=$bypassBuffer")

        // Cancel any pending sync job
        activeSyncJob?.cancel()

        // If no track, just pause and clear/set queue
        if (currentTrack == null) {
            applyQueueWithoutTrack(queue)
            return
        }

        bufferingTrackId = currentTrack.id
        val generation = ++currentTrackGeneration

        scope.launch {
            // Verify we're still on the same track generation (no newer track change arrived)
            if (currentTrackGeneration != generation) {
                Timber
                    .tag(
                        TAG,
                    ).d("Skipping stale track generation: $generation vs current $currentTrackGeneration (track ${currentTrack.id})")
                return@launch
            }

            if (ListenTogetherPlayerBridge.player == null) return@launch
            isSyncing = true
            ListenTogetherPlayerBridge.allowInternalSync = true

            try {
                // Re-verify generation before applying media items (critical section)
                if (currentTrackGeneration != generation) {
                    Timber.tag(TAG).d("Stale generation detected before setMediaItems: $generation vs $currentTrackGeneration")
                    return@launch
                }

                // Apply queue/media
                val mediaItems =
                    canonicalPlaybackQueue(currentTrack, queue.orEmpty())
                        .map { ListenTogetherPlayerBridge.trackToMediaItem(it) }
                ListenTogetherPlayerBridge.setMediaItemsForSync(mediaItems, 0, initialPosition)

                ListenTogetherPlayerBridge.seekTo(initialPosition)

                if (bypassBuffer) {
                    playbackActions.applyBypassPlayback(
                        currentTrack.id, isPlaying, effectivePlaying, position, effectiveAtServerTime,
                    )

                    // Clear sync state
                    pendingSyncState = null
                    bufferingTrackId = null
                    bufferCompleteReceivedForTrack = null
                } else {
                    bufferHostTrack(currentTrack, effectivePlaying, position, effectiveAtServerTime)
                }
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Error applying playback state")
            } finally {
                ListenTogetherPlayerBridge.allowInternalSync = false
                delay(200)
                isSyncing = false
            }
        }
    }

    @UnstableApi
    private fun applyQueueWithoutTrack(queue: List<TrackInfo>?) {
        Timber.tag(TAG).d("No track in state, pausing")
        val generation = ++currentTrackGeneration
        scope.launch {
            // Verify we're still on the same track generation (no newer track change arrived)
            if (currentTrackGeneration != generation) {
                Timber.tag(TAG).d("Skipping stale track generation: $generation vs current $currentTrackGeneration")
                return@launch
            }

            if (ListenTogetherPlayerBridge.player == null) return@launch
            isSyncing = true
            ListenTogetherPlayerBridge.allowInternalSync = true
            try {
                val mediaItems = queue?.takeIf { it.isNotEmpty() }?.map { ListenTogetherPlayerBridge.trackToMediaItem(it) }
                if (mediaItems != null) {
                    ListenTogetherPlayerBridge.setMediaItemsForSync(mediaItems)
                } else {
                    ListenTogetherPlayerBridge.clearMediaItemsForSync()
                }
                ListenTogetherPlayerBridge.pause()
            } finally {
                ListenTogetherPlayerBridge.allowInternalSync = false
                isSyncing = false
            }
        }
    }

    @UnstableApi
    private fun bufferHostTrack(
        currentTrack: TrackInfo,
        effectivePlaying: Boolean,
        position: Long,
        effectiveAtServerTime: Long?,
    ) {
        // Normal sync: pause, store pending, send buffer_ready.
        // effectivePlaying keeps a locally-paused guest paused after the buffer
        // completes even when the host is playing.
        ListenTogetherPlayerBridge.pause()
        pendingSyncState =
            SyncStatePayload(
                currentTrack = currentTrack,
                isPlaying = effectivePlaying,
                position = position,
                lastUpdate = effectiveAtServerTime ?: 0L,
            )
        applyPendingSyncIfReady()
        client.sendBufferReady(currentTrack.id)
    }

    /** Prepares the fallback guest [androidx.media3.common.MediaItem], waits for STATE_READY, then pauses and stores pending sync before signaling readiness. */
    @UnstableApi
    private fun syncToTrack(
        track: TrackInfo,
        shouldPlay: Boolean,
        position: Long,
    ) {
        Timber.tag(TAG).d("syncToTrack: ${track.title}, play: $shouldPlay, pos: $position")

        // Track which buffer-complete we expect for this load
        bufferingTrackId = track.id
        val generation = currentTrackGeneration

        activeSyncJob?.cancel()
        activeSyncJob =
            scope.launch {
                try {
                    // Check if a newer track change arrived - skip this load if stale
                    if (currentTrackGeneration != generation) {
                        Timber
                            .tag(
                                TAG,
                            ).d("Skipping stale syncToTrack for ${track.id} (generation $generation vs $currentTrackGeneration)")
                        isSyncing = false
                        return@launch
                    }

                    if (ListenTogetherPlayerBridge.player == null) {
                        isSyncing = false
                        return@launch
                    }
                    isSyncing = true
                    ListenTogetherPlayerBridge.allowInternalSync = true
                    try {
                        val preparation = prepareGuestTrack(track, TAG) { currentTrackGeneration == generation }
                        if (preparation == GuestTrackPreparation.Abandoned) return@launch

                        // Do NOT seek here; defer the exact seek until after the server signals buffer-complete
                        // Ensure paused state before signaling ready
                        ListenTogetherPlayerBridge.pause()

                        // Store pending sync (guest will apply seek + play/pause after BufferComplete)
                        pendingSyncState =
                            SyncStatePayload(
                                currentTrack = track,
                                isPlaying = shouldPlay,
                                position = position,
                                lastUpdate = 0L,
                            )

                        // Apply immediately if buffer-complete already arrived
                        applyPendingSyncIfReady()

                        // Signal we're ready to play
                        client.sendBufferReady(track.id)
                        Timber
                            .tag(
                                TAG,
                            ).d("Sent buffer ready for ${track.id}, pending sync stored: pos=$position, play=$shouldPlay")

                        // Minimal delay before accepting sync commands
                        delay(100)
                    } finally {
                        ListenTogetherPlayerBridge.allowInternalSync = false
                        isSyncing = false
                    }
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Error syncing to track")
                    ListenTogetherPlayerBridge.allowInternalSync = false
                    isSyncing = false
                }
            }
    }

    fun recordLocalPlayPause(playWhenReady: Boolean) {
        if (client.isHost || !client.isInRoom) return
        guestLocalPause = !playWhenReady
        Timber.tag(TAG).d("Guest play/pause intent: playWhenReady=$playWhenReady, guestLocalPause=$guestLocalPause")
        if (playWhenReady) requestSync()
    }

    /** Request sync state from server (for guests to re-sync); call this when a guest presses play/pause to sync with host. */
    fun requestSync() {
        if (!client.isInRoom || client.isHost) {
            Timber.tag(TAG).d("requestSync: not applicable (isInRoom=${client.isInRoom}, isHost=${client.isHost})")
            return
        }
        Timber.tag(TAG).d("Requesting sync from server")
        client.requestSync()
    }
}
