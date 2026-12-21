// Metrolist Project (C) 2026, licensed under GPL-3.0. See git history for contributors.

package app.n_zik.android.listentogether.transport

import okhttp3.HttpUrl
import app.n_zik.android.R
import app.n_zik.android.listentogether.BufferCompletePayload
import app.n_zik.android.listentogether.BufferWaitPayload
import app.n_zik.android.listentogether.ErrorPayload
import app.n_zik.android.listentogether.HostChangedPayload
import app.n_zik.android.listentogether.JoinApprovedPayload
import app.n_zik.android.listentogether.JoinRejectedPayload
import app.n_zik.android.listentogether.JoinRequestPayload
import app.n_zik.android.listentogether.KickedPayload
import app.n_zik.android.listentogether.ListenTogetherEvent
import app.n_zik.android.listentogether.LogLevel
import app.n_zik.android.listentogether.MessageCodec
import app.n_zik.android.listentogether.MessageTypes
import app.n_zik.android.listentogether.PlaybackActionPayload
import app.n_zik.android.listentogether.PongPayload
import app.n_zik.android.listentogether.ReconnectedPayload
import app.n_zik.android.listentogether.RoomCreatedPayload
import app.n_zik.android.listentogether.RoomRole
import app.n_zik.android.listentogether.SuggestionApprovedPayload
import app.n_zik.android.listentogether.SuggestionReceivedPayload
import app.n_zik.android.listentogether.SuggestionRejectedPayload
import app.n_zik.android.listentogether.SyncStatePayload
import app.n_zik.android.listentogether.UserDisconnectedPayload
import app.n_zik.android.listentogether.UserJoinedPayload
import app.n_zik.android.listentogether.UserLeftPayload
import app.n_zik.android.listentogether.UserReconnectedPayload
import app.n_zik.android.listentogether.playback.dispatchBufferComplete
import app.n_zik.android.listentogether.playback.dispatchBufferWait
import app.n_zik.android.listentogether.room.ListenTogetherRoomSession

/** Decodes binary envelopes and routes typed payloads on the client's socket callback. */
internal class ListenTogetherIncomingMessages(
    private val codec: MessageCodec,
    private val eventLog: ListenTogetherLog,
    private val room: ListenTogetherRoomSession,
    private val emitEvent: (ListenTogetherEvent) -> Unit,
) {
    fun receive(data: ByteArray, serverUrl: HttpUrl, connection: ListenTogetherConnection) {
        eventLog.log(LogLevel.DEBUG, R.string.listen_together_log_event_received_message, eventLog.logDetail(R.string.listen_together_log_detail_message_bytes, data.size))

        try {
            // Decode message using Protobuf
            val (msgType, payloadBytes) = codec.decode(data)

            when (msgType) {
                MessageTypes.ROOM_CREATED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? RoomCreatedPayload ?: return
                    room.roomCreated(payload, serverUrl)
                }

                MessageTypes.JOIN_REQUEST -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? JoinRequestPayload ?: return
                    room.moderation.onJoinRequest(payload)
                }

                MessageTypes.JOIN_APPROVED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? JoinApprovedPayload ?: return
                    room.joinApproved(payload, serverUrl)
                }

                MessageTypes.JOIN_REJECTED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? JoinRejectedPayload ?: return
                    eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_join_rejected, eventLog.logReason(payload.reason))
                    emitEvent(ListenTogetherEvent.JoinRejected(payload.reason))
                }

                MessageTypes.USER_JOINED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? UserJoinedPayload ?: return
                    room.userJoined(payload)
                }

                MessageTypes.USER_LEFT -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? UserLeftPayload ?: return
                    room.userLeft(payload)
                }

                MessageTypes.HOST_CHANGED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? HostChangedPayload ?: return
                    room.hostChanged(payload)
                }

                MessageTypes.KICKED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? KickedPayload ?: return
                    room.kicked(payload)
                }

                MessageTypes.SYNC_PLAYBACK -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? PlaybackActionPayload ?: return
                    room.playback.receiveAction(payload)
                }

                MessageTypes.BUFFER_WAIT -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? BufferWaitPayload ?: return
                    dispatchBufferWait(payload, eventLog, emitEvent)
                }

                MessageTypes.BUFFER_COMPLETE -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? BufferCompletePayload ?: return
                    dispatchBufferComplete(payload, eventLog, emitEvent)
                }

                MessageTypes.SYNC_STATE -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? SyncStatePayload ?: return
                    room.playback.receiveSnapshot(payload)
                }

                MessageTypes.SUGGESTION_RECEIVED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? SuggestionReceivedPayload ?: return
                    room.moderation.onSuggestionReceived(payload)
                }

                MessageTypes.SUGGESTION_APPROVED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? SuggestionApprovedPayload ?: return
                    room.moderation.onSuggestionApproved(payload)
                }

                MessageTypes.SUGGESTION_REJECTED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? SuggestionRejectedPayload ?: return
                    room.moderation.onSuggestionRejected(payload)
                }

                MessageTypes.ERROR -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? ErrorPayload ?: return
                    eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_server_error, eventLog.logDetail(R.string.listen_together_log_detail_code_message, payload.code, payload.message))
                    if (payload.code == "session_not_found") room.sessionNotFound(serverUrl, connection)
                    emitEvent(ListenTogetherEvent.ServerError(payload.code, payload.message))
                }

                MessageTypes.PONG -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? PongPayload
                    if (payload != null) {
                        if (connection.recordPong(payload) && room.role.value == RoomRole.GUEST) room.playback.requestSync()
                    }
                    eventLog.log(LogLevel.DEBUG, R.string.listen_together_log_event_pong_received)
                }

                MessageTypes.RECONNECTED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? ReconnectedPayload ?: return
                    room.reconnected(payload, serverUrl, connection)
                }

                MessageTypes.USER_RECONNECTED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? UserReconnectedPayload ?: return
                    room.userReconnected(payload)
                }

                MessageTypes.USER_DISCONNECTED -> {
                    val payload = codec.decodePayload(msgType, payloadBytes) as? UserDisconnectedPayload ?: return
                    room.userDisconnected(payload)
                }

                else -> {
                    eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_unknown_message_type, msgType)
                }
            }
        } catch (e: Exception) {
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_error_parsing_message, e.message)
        }
    }
}
