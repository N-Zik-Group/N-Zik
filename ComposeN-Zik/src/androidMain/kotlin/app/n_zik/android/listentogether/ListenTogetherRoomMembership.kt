package app.n_zik.android.listentogether

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

import app.n_zik.android.R

internal fun MutableStateFlow<RoomState?>.memberJoined(
    payload: UserJoinedPayload,
    pendingJoinRequests: MutableStateFlow<List<JoinRequestPayload>>,
    cancelJoinRequest: (String) -> Unit,
    eventLog: ListenTogetherLog,
    emitEvent: (ListenTogetherEvent) -> Unit,
) {
    update { room -> room?.copy(users = room.users + UserInfo(payload.userId, payload.username, false)) }
    pendingJoinRequests.update { requests -> requests.filter { it.userId != payload.userId } }
    cancelJoinRequest(payload.userId)
    eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_user_joined, payload.username)
    emitEvent(ListenTogetherEvent.UserJoined(payload.userId, payload.username))
}

internal fun MutableStateFlow<RoomState?>.memberLeft(
    payload: UserLeftPayload,
    eventLog: ListenTogetherLog,
    emitEvent: (ListenTogetherEvent) -> Unit,
) {
    update { room -> room?.copy(users = room.users.filter { it.userId != payload.userId }) }
    eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_user_left, payload.username)
    emitEvent(ListenTogetherEvent.UserLeft(payload.userId, payload.username))
}

internal fun MutableStateFlow<RoomState?>.memberReconnected(
    payload: UserReconnectedPayload,
    eventLog: ListenTogetherLog,
    emitEvent: (ListenTogetherEvent) -> Unit,
) {
    updateMemberConnection(payload.userId, connected = true)
    eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_user_reconnected, payload.username)
    emitEvent(ListenTogetherEvent.UserReconnected(payload.userId, payload.username))
}

internal fun MutableStateFlow<RoomState?>.memberDisconnected(
    payload: UserDisconnectedPayload,
    eventLog: ListenTogetherLog,
    emitEvent: (ListenTogetherEvent) -> Unit,
) {
    updateMemberConnection(payload.userId, connected = false)
    eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_user_temporarily_disconnected, payload.username)
    emitEvent(ListenTogetherEvent.UserDisconnected(payload.userId, payload.username))
}

private fun MutableStateFlow<RoomState?>.updateMemberConnection(userId: String, connected: Boolean) {
    update { room ->
        room?.copy(users = room.users.map { user ->
            if (user.userId == userId) user.copy(isConnected = connected) else user
        })
    }
}
