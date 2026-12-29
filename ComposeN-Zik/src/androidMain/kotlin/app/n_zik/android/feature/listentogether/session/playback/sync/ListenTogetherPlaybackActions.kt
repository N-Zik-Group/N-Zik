// Ported from Metrolist (GPL-3.0, https://github.com/MetrolistGroup/Metrolist).
// The guestNeedsTrackReconcile predicate rejects null targets before guarded assertions.

package app.n_zik.android.feature.listentogether.session.playback.sync

import kotlin.math.abs
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.StateFlow
import timber.log.Timber
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActionPayload
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActions
import app.n_zik.android.feature.listentogether.session.transport.RoomState
import app.n_zik.android.feature.listentogether.session.transport.TrackInfo
import app.n_zik.android.feature.listentogether.session.transport.currentTrackOrNull
import app.n_zik.android.feature.listentogether.session.playback.guest.ListenTogetherGuestPlayback
import app.n_zik.android.feature.listentogether.session.playback.guest.ListenTogetherGuestQueue
import app.n_zik.android.feature.listentogether.session.playback.guest.guestNeedsTrackReconcile
import app.n_zik.android.feature.listentogether.session.playback.guest.listenTogetherLocalTrackId
import app.n_zik.android.feature.listentogether.session.transport.positionOrNull
import app.n_zik.android.feature.listentogether.session.transport.queue
import app.n_zik.android.feature.listentogether.session.transport.serverTimeOrNull
import app.n_zik.android.feature.listentogether.session.transport.trackIdOrNull
import app.n_zik.android.feature.listentogether.session.transport.trackInfoOrNull
import app.n_zik.android.feature.listentogether.session.transport.volumeOrNull

private const val TAG = "ListenTogetherManager"

internal class ListenTogetherPlaybackActions(
    private val client: ListenTogetherClient,
    private val roomState: StateFlow<RoomState?>,
    private val syncHostVolumeEnabled: StateFlow<Boolean>,
    private val guestPlayback: ListenTogetherGuestPlayback,
    private val guestQueue: ListenTogetherGuestQueue,
    private val driftCorrection: ListenTogetherDriftCorrection,
) {
    fun applyHostVolumeIfNeeded(volume: Float?) {
        if (!syncHostVolumeEnabled.value || client.isHost || !client.isInRoom) return
        val target = volume?.coerceIn(0f, 1f) ?: return
        // N-Zik has no service-level volume flow; set it directly on the ExoPlayer.
        ListenTogetherPlayerBridge.player?.volume = target
    }

    suspend fun applyBypassPlayback(
        trackId: String,
        isPlaying: Boolean,
        effectivePlaying: Boolean,
        position: Long,
        effectiveAtServerTime: Long?,
    ) {
        // Manual sync/reconnect: apply play/pause immediately, no buffer protocol
        Timber.tag(TAG).d("Bypass buffer: immediately applying play=$isPlaying at pos=$position")

        // Bounded readiness wait — play/pause is applied either way
        // (ExoPlayer queues playWhenReady until the stream is ready);
        // dropping the play on a not-ready outcome left guests stuck
        // paused after a reconnect when the stream took longer than
        // the budget to load (user report).
        val readyWait = runBypassReadyWait(
            isReady = { ListenTogetherPlayerBridge.player?.playbackState == Player.STATE_READY },
        )
        if (readyWait.ready) {
            Timber.tag(TAG).d("Player ready after ${readyWait.waitedMs}ms, seeking to corrected position")
        } else {
            Timber
                .tag(
                    TAG,
                ).w("Player not ready after ${readyWait.waitedMs}ms during bypass sync — play/pause will be queued until the stream is ready")
        }
        val readyPosition = client.positionAtServerTime(position, effectiveAtServerTime, isPlaying)
        Timber.tag(TAG).d("Bypass: seeking to $readyPosition")
        ListenTogetherPlayerBridge.seekTo(readyPosition)
        if (effectivePlaying) {
            ListenTogetherPlayerBridge.play()
            driftCorrection.start(trackId, position, effectiveAtServerTime)
            Timber.tag(TAG).d("Bypass: PLAY issued")
        } else {
            ListenTogetherPlayerBridge.pause()
            Timber.tag(TAG).d("Bypass: PAUSE issued (guestLocalPause=${guestPlayback.guestLocalPause})")
        }
    }

    @UnstableApi
    private fun applyCanonicalUpcomingQueue(
        queue: List<TrackInfo>,
    ) {
        guestQueue.applyCanonicalUpcomingQueue(queue, roomState, ::listenTogetherLocalTrackId) { state, currentTrack ->
            guestPlayback.applyPlaybackState(
                currentTrack = currentTrack,
                isPlaying = state.isPlaying,
                position = state.position,
                queue = queue,
                effectiveAtServerTime = state.lastUpdate,
                bypassBuffer = true,
            )
        }
    }

    /**
     * Reload guest playback from [roomState] when it matches [expectedTrackId], else ask the server.
     */
    private fun reconcileGuestToHostTrack(
        expectedTrackId: String,
        wantPlaying: Boolean,
        positionMs: Long,
    ) {
        val snapshot = roomState.value
        val serverTrack = snapshot?.currentTrackOrNull
        val queue = snapshot?.queue?.takeIf { it.isNotEmpty() }
        if (serverTrack?.id == expectedTrackId) {
            Timber
                .tag(TAG)
                .w("Guest: wrong local track — reloading ${serverTrack.title} from room state")
            guestPlayback.applyPlaybackState(
                currentTrack = serverTrack,
                isPlaying = wantPlaying,
                position = positionMs,
                queue = queue,
                bypassBuffer = true,
            )
        } else {
            Timber
                .tag(TAG)
                .w(
                    "Guest: track mismatch (PLAY/PAUSE expected id=$expectedTrackId, room has ${serverTrack?.id}) — requestSync",
                )
            client.requestSync()
        }
    }

    @UnstableApi
    fun handlePlaybackSync(action: PlaybackActionPayload) {
        if (!guestPlayback.acceptRevision(action.revision, source = "playback")) return
        val player = ListenTogetherPlayerBridge.player
        if (player == null) {
            Timber.tag(TAG).w("Cannot sync playback - no player")
            return
        }
        val actionPosition = action.positionOrNull

        Timber.tag(TAG).d("Handling playback sync: ${action.action}, position: $actionPosition")

        guestPlayback.beginSync()

        try {
            when (action.action) {
                PlaybackActions.PLAY -> applyPlay(action, player)
                PlaybackActions.PAUSE -> applyPause(action, player)
                PlaybackActions.SEEK -> applySeek(action, player)
                PlaybackActions.CHANGE_TRACK -> applyTrackChange(action)

                PlaybackActions.SKIP_NEXT -> {
                    Timber.tag(TAG).d("Guest: SKIP_NEXT")
                    ListenTogetherPlayerBridge.seekToNext()
                }

                PlaybackActions.SKIP_PREV -> {
                    Timber.tag(TAG).d("Guest: SKIP_PREV")
                    ListenTogetherPlayerBridge.seekToPrevious()
                }

                PlaybackActions.QUEUE_ADD,
                PlaybackActions.QUEUE_REMOVE,
                PlaybackActions.QUEUE_CLEAR -> guestQueue.applyGuestQueueAction(
                    action, action.trackInfoOrNull, action.trackIdOrNull, ::applyCanonicalUpcomingQueue,
                )

                PlaybackActions.SET_VOLUME -> {
                    applyHostVolumeIfNeeded(action.volumeOrNull)
                }

                PlaybackActions.SYNC_QUEUE -> syncQueue(action)
            }
        } finally {
            // Minimal delay to prevent feedback loops
            guestPlayback.finishSyncAfterFeedbackDelay()
        }
    }

    @UnstableApi
    private fun applyPlay(action: PlaybackActionPayload, player: Player) {
        val actionServerTime = action.serverTimeOrNull
        val basePos = action.positionOrNull ?: 0L
        val adjustedPos = client.positionAtServerTime(basePos, actionServerTime, isPlaying = true)

        Timber.tag(TAG).d("Guest: PLAY at position $adjustedPos, currently playing=${player.playWhenReady}")

        val playTarget = action.trackIdOrNull
        if (guestPlayback.bufferingTrackId != null &&
            playTarget != null &&
            playTarget != guestPlayback.bufferingTrackId
        ) {
            Timber
                .tag(TAG)
                .w("Guest PLAY target changed while buffering, switching tracks")
            guestPlayback.abandonBufferedTrack()
            reconcileGuestToHostTrack(
                playTarget,
                // Locally-paused guest: load the host track but stay paused (the guest's
                // play tap will resync + resume).
                wantPlaying = !guestPlayback.guestLocalPause,
                positionMs = adjustedPos,
            )
            return
        }

        if (guestPlayback.bufferingTrackId != null) {
            guestPlayback.storePendingAction(
                isPlaying = { !guestPlayback.guestLocalPause },
                position = basePos,
                serverTime = actionServerTime,
                revision = action.revision,
            )
            guestPlayback.applyPendingSyncIfReady()
            return
        }

        if (guestNeedsTrackReconcile(playTarget, listenTogetherLocalTrackId())) {
            reconcileGuestToHostTrack(
                checkNotNull(playTarget),
                wantPlaying = !guestPlayback.guestLocalPause,
                positionMs = adjustedPos,
            )
            return
        }

        syncPlayingPosition(player, adjustedPos)
    }

    private fun syncPlayingPosition(player: Player, adjustedPos: Long) {
        val posDiff = abs(player.currentPosition - adjustedPos)
        val alreadyPlaying = player.playWhenReady
        if (alreadyPlaying) {
            // PLAY is also the host heartbeat, so ordinary drift must not interrupt playback.
            if (shouldSeekDuringActivePlayback(posDiff, player.playbackState == Player.STATE_READY)) {
                driftCorrection.cancel()
                Timber.tag(TAG).d("Guest: hard sync ${player.currentPosition} -> $adjustedPos (diff ${posDiff}ms)")
                ListenTogetherPlayerBridge.seekTo(adjustedPos)
            }
        } else {
            driftCorrection.cancel()
            if (posDiff > SOFT_SYNC_THRESHOLD_MS) {
                ListenTogetherPlayerBridge.seekTo(adjustedPos)
            }
            if (guestPlayback.guestLocalPause) {
                // Locally-paused guest: the host's PLAY (skip / resume / heartbeat) must
                // not resume them. The position is synced above so the guest's play
                // tap resumes at the host position (spec-listen-together-guest-lock-hardening).
                Timber.tag(TAG).d("Guest: keeping local pause across host PLAY (position synced only)")
            } else {
                ListenTogetherPlayerBridge.play()
            }
        }
    }

    @UnstableApi
    private fun applyPause(action: PlaybackActionPayload, player: Player) {
        val pos = action.positionOrNull ?: 0L
        driftCorrection.cancel()

        Timber.tag(TAG).d("Guest: PAUSE at position $pos, currently playing=${player.playWhenReady}")

        val pauseTarget = action.trackIdOrNull
        if (guestPlayback.bufferingTrackId != null &&
            pauseTarget != null &&
            pauseTarget != guestPlayback.bufferingTrackId
        ) {
            guestPlayback.abandonBufferedTrack()
            reconcileGuestToHostTrack(pauseTarget, wantPlaying = false, positionMs = pos)
            return
        }

        if (guestPlayback.bufferingTrackId != null) {
            guestPlayback.storePendingAction(
                isPlaying = { false },
                position = pos,
                serverTime = action.serverTimeOrNull,
                revision = action.revision,
            )
            guestPlayback.applyPendingSyncIfReady()
            return
        }

        if (guestNeedsTrackReconcile(pauseTarget, listenTogetherLocalTrackId())) {
            reconcileGuestToHostTrack(checkNotNull(pauseTarget), wantPlaying = false, positionMs = pos)
            return
        }

        val posDiff = abs(player.currentPosition - pos)
        if (player.playWhenReady) {
            Timber.tag(TAG).d("Guest: Pausing playback")
            ListenTogetherPlayerBridge.pause()
        }

        if (posDiff > SOFT_SYNC_THRESHOLD_MS) {
            Timber.tag(TAG).d("Guest: PAUSE seeking ${player.currentPosition} -> $pos (diff ${posDiff}ms)")
            ListenTogetherPlayerBridge.seekTo(pos)
        }
    }

    @UnstableApi
    private fun applySeek(action: PlaybackActionPayload, player: Player) {
        val actionServerTime = action.serverTimeOrNull
        val pos = action.positionOrNull ?: 0L
        val playing = roomState.value?.isPlaying == true
        val adjustedPos = client.positionAtServerTime(pos, actionServerTime, playing)

        val seekTarget = action.trackIdOrNull
        if (guestPlayback.bufferingTrackId != null && (seekTarget == null || seekTarget == guestPlayback.bufferingTrackId)) {
            guestPlayback.storePendingAction(
                isPlaying = { playing && !guestPlayback.guestLocalPause },
                position = pos,
                serverTime = actionServerTime,
                revision = action.revision,
                preservePendingPlaying = true,
            )
            return
        }
        if (guestNeedsTrackReconcile(seekTarget, listenTogetherLocalTrackId())) {
            if (seekTarget != null) {
                reconcileGuestToHostTrack(
                    seekTarget,
                    wantPlaying = player.playWhenReady,
                    positionMs = adjustedPos,
                )
            } else {
                client.requestSync()
            }
            return
        }

        driftCorrection.cancel()
        if (abs(player.currentPosition - adjustedPos) > SOFT_SYNC_THRESHOLD_MS) {
            ListenTogetherPlayerBridge.seekTo(adjustedPos)
        }
        if (playing) {
            driftCorrection.start(seekTarget, pos, actionServerTime)
        }
    }

    @UnstableApi
    private fun applyTrackChange(action: PlaybackActionPayload) {
        driftCorrection.cancel()
        action.trackInfoOrNull?.let { track ->
            Timber.tag(TAG).d("Guest: CHANGE_TRACK, queue size=${action.queue?.size}")

            // If we have a queue, use it! This is the "smart" sync path.
            if (action.revision > 0L || !action.queue.isNullOrEmpty()) {
                guestPlayback.applyPlaybackState(
                    currentTrack = track,
                    isPlaying = false, // Will be updated by subsequent PLAY or pending sync
                    position = 0,
                    queue = action.queue.orEmpty(),
                )
            } else {
                // Fallback (no queue provided): load the single track
                guestPlayback.loadLegacyTrack(track)
            }
        }
    }

    @UnstableApi
    private fun syncQueue(action: PlaybackActionPayload) {
        guestQueue.invalidate()
        val queue = action.queue ?: return
        Timber.tag(TAG).d("Guest: SYNC_QUEUE size=${queue.size}")
        if (queue.isEmpty()) {
            // The host cleaned its player (mini-player dismiss): mirror the clean on
            // the guest, clear the queue and pause, so the guest's mini-player
            // disappears too (spec-listen-together-guest-lock-hardening).
            Timber.tag(TAG).d("Guest: SYNC_QUEUE empty, host cleaned the player, clearing + pausing")
            // Reset the sync state machine exactly like cleanup() and every other
            // transition (review finding): without this, a stale pending sync /
            // buffer-complete flag would let applyPendingSyncIfReady fire early
            // with the pre-clean position if the host restarts the same track.
            guestPlayback.clearBufferedQueueSync()
            driftCorrection.cancel()
            ListenTogetherPlayerBridge.allowInternalSync = true
            try {
                ListenTogetherPlayerBridge.clearMediaItemsForSync()
                ListenTogetherPlayerBridge.pause()
            } finally {
                ListenTogetherPlayerBridge.allowInternalSync = false
            }
            return
        }
        if (action.revision > 0L) {
            applyCanonicalUpcomingQueue(queue)
            return
        }
        // Cancel any pending "smart" sync in favor of this authoritative queue
        guestPlayback.cancelActiveSync()

        guestQueue.replaceLegacy(queue, ::listenTogetherLocalTrackId, roomState)
    }
}
