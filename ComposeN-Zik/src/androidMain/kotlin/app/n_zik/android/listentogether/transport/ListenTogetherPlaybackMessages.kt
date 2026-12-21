package app.n_zik.android.listentogether.transport

import com.google.protobuf.MessageLite
import kotlinx.coroutines.flow.MutableStateFlow
import app.n_zik.android.R
import app.n_zik.android.listentogether.BufferReadyPayload
import app.n_zik.android.listentogether.ListenTogetherEvent
import app.n_zik.android.listentogether.LogLevel
import app.n_zik.android.listentogether.MessageTypes
import app.n_zik.android.listentogether.PlaybackActionPayload
import app.n_zik.android.listentogether.PlaybackActions
import app.n_zik.android.listentogether.RoomRole
import app.n_zik.android.listentogether.RoomState
import app.n_zik.android.listentogether.SyncStatePayload
import app.n_zik.android.listentogether.TrackInfo
import app.n_zik.android.listentogether.queue
import app.n_zik.android.listentogether.room.applyPlaybackAction
import app.n_zik.android.listentogether.room.applyPlaybackSnapshot

internal class ListenTogetherPlaybackMessages(
    private val roomState: MutableStateFlow<RoomState?>,
    private val role: () -> RoomRole,
    private val eventLog: ListenTogetherLog,
    private val acceptPlaybackRevision: (Long) -> Boolean,
    private val emitEvent: (ListenTogetherEvent) -> Unit,
    private val serverTimeNow: () -> Long?,
    private val sendMessage: (String, MessageLite?) -> Boolean,
) {
    fun receiveAction(payload: PlaybackActionPayload) {
        if (!acceptPlaybackRevision(payload.revision)) {
            eventLog.log(LogLevel.DEBUG, R.string.listen_together_log_event_discarding_stale_playback_event, eventLog.logDetail(R.string.listen_together_log_detail_revision, payload.revision))
            return
        }
        eventLog.log(LogLevel.DEBUG, R.string.listen_together_log_event_playback_sync, eventLog.logDetail(R.string.listen_together_log_detail_action, payload.action))

        roomState.applyPlaybackAction(payload)

        emitEvent(ListenTogetherEvent.PlaybackSync(payload))
    }

    fun receiveSnapshot(payload: SyncStatePayload) {
        if (!acceptPlaybackRevision(payload.revision)) {
            eventLog.log(LogLevel.DEBUG, R.string.listen_together_log_event_discarding_stale_sync_state, eventLog.logDetail(R.string.listen_together_log_detail_revision, payload.revision))
            return
        }
        roomState.applyPlaybackSnapshot(payload)
        eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_sync_state_received, eventLog.logDetail(R.string.listen_together_log_detail_playback_state, payload.isPlaying, payload.position))
        emitEvent(ListenTogetherEvent.SyncStateReceived(payload))
    }

    /** Send a playback action (host only) */
    fun sendAction(
        action: String,
        trackId: String?,
        position: Long?,
        trackInfo: TrackInfo?,
        insertNext: Boolean?,
        queue: List<TrackInfo>?,
        queueTitle: String?,
        volume: Float?,
    ) {
        if (role() != RoomRole.HOST) {
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_cannot_control_playback, eventLog.logDetail(R.string.listen_together_log_detail_not_host))
            return
        }
        sendMessage(
            MessageTypes.PLAYBACK_ACTION,
            PlaybackActionPayload(
                action,
                trackId,
                position,
                trackInfo,
                insertNext,
                queue,
                queueTitle,
                volume,
                capturedAtServerTime =
                    serverTimeNow().takeIf {
                        position != null &&
                            (action == PlaybackActions.PLAY || action == PlaybackActions.PAUSE || action == PlaybackActions.SEEK)
                    },
            ),
        )
    }

    /** Signal that buffering is complete for the current track */
    fun sendBufferReady(trackId: String) {
        val sanitizedTrackId = trackId.trim()
        if (sanitizedTrackId.isEmpty()) {
            eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_skipping_buffer_ready, eventLog.logDetail(R.string.listen_together_log_detail_blank_track_id))
            return
        }
        sendMessage(MessageTypes.BUFFER_READY, BufferReadyPayload(sanitizedTrackId))
    }

    /** Request current playback state from server (for guest re-sync) */
    fun requestSync() {
        if (roomState.value == null) {
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_cannot_request_sync, eventLog.logDetail(R.string.listen_together_log_detail_not_in_room))
            return
        }
        eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_requesting_sync_state_from_server)
        sendMessage(MessageTypes.REQUEST_SYNC, null)
    }
}
