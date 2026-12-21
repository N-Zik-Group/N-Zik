// Metrolist Project (C) 2026, licensed under GPL-3.0. See git history for contributors.

package app.n_zik.android.feature.listentogether.session.room

import java.util.concurrent.atomic.AtomicLong
import android.content.Context
import com.google.protobuf.MessageLite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import app.n_zik.android.R
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.listentogether.session.transport.CreateRoomPayload
import app.n_zik.android.feature.listentogether.session.transport.HostChangedPayload
import app.n_zik.android.feature.listentogether.session.transport.JoinApprovedPayload
import app.n_zik.android.feature.listentogether.session.transport.JoinRequestPayload
import app.n_zik.android.feature.listentogether.session.transport.JoinRoomPayload
import app.n_zik.android.feature.listentogether.session.transport.KickedPayload
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherEvent
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherServers
import app.n_zik.android.feature.listentogether.session.transport.LogLevel
import app.n_zik.android.feature.listentogether.session.transport.MessageTypes
import app.n_zik.android.feature.listentogether.session.transport.PendingAction
import app.n_zik.android.feature.listentogether.session.transport.ReconnectedPayload
import app.n_zik.android.feature.listentogether.session.transport.RoomCreatedPayload
import app.n_zik.android.feature.listentogether.session.transport.RoomRole
import app.n_zik.android.feature.listentogether.session.transport.RoomState
import app.n_zik.android.feature.listentogether.session.transport.SuggestionReceivedPayload
import app.n_zik.android.feature.listentogether.session.transport.UserDisconnectedPayload
import app.n_zik.android.feature.listentogether.session.transport.UserInfo
import app.n_zik.android.feature.listentogether.session.transport.UserJoinedPayload
import app.n_zik.android.feature.listentogether.session.transport.UserLeftPayload
import app.n_zik.android.feature.listentogether.session.transport.UserReconnectedPayload
import app.n_zik.android.feature.listentogether.session.transport.copy
import app.n_zik.android.feature.listentogether.session.playback.policy.ListenTogetherWakeLock
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherConnection
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherLog
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherPlaybackMessages
import app.n_zik.android.feature.listentogether.session.transport.migrateListenTogetherServerUrl
import app.n_zik.android.feature.listentogether.session.transport.users

/** Owns room state, pending room actions and persisted recovery credentials. */
internal class ListenTogetherRoomSession(
    private val context: Context,
    private val monitor: Any,
    private val scope: CoroutineScope,
    private val eventLog: ListenTogetherLog,
    private val emitEvent: (ListenTogetherEvent) -> Unit,
    private val sendMessage: (String, MessageLite?) -> Boolean,
    serverTimeNow: () -> Long?,
) {
    private companion object {
        const val SESSION_GRACE_PERIOD_MS = 10 * 60 * 1000L // 10 minutes
    }

    private val _roomState = MutableStateFlow<RoomState?>(null)
    val roomState: StateFlow<RoomState?> = _roomState.asStateFlow()

    private val _role = MutableStateFlow(RoomRole.NONE)
    val role: StateFlow<RoomRole> = _role.asStateFlow()

    private val _userId = MutableStateFlow<String?>(null)
    val userId: StateFlow<String?> = _userId.asStateFlow()

    private val _pendingJoinRequests = MutableStateFlow<List<JoinRequestPayload>>(emptyList())
    val pendingJoinRequests: StateFlow<List<JoinRequestPayload>> = _pendingJoinRequests.asStateFlow()

    private val _pendingSuggestions = MutableStateFlow<List<SuggestionReceivedPayload>>(emptyList())
    val pendingSuggestions: StateFlow<List<SuggestionReceivedPayload>> = _pendingSuggestions.asStateFlow()

    // The startup coroutine reads preferences immediately after launch.
    private val sessionPreferences = ListenTogetherSessionPreferences(context)
    val blockedUsernames: StateFlow<Set<String>> = sessionPreferences.blockedUsernames

    private val blockedUsers = ListenTogetherBlockedUsers(sessionPreferences, scope, eventLog)
    val playback = ListenTogetherPlaybackMessages(
        roomState = _roomState,
        role = { _role.value },
        eventLog = eventLog,
        acceptPlaybackRevision = ::acceptPlaybackRevision,
        emitEvent = emitEvent,
        serverTimeNow = serverTimeNow,
        sendMessage = sendMessage,
    )

    // Signals that the async persisted-session load has finished, so the
    // manager can auto-reconnect to a fresh session (grace window) right after it.
    private val _persistedSessionLoaded = MutableStateFlow(false)
    val persistedSessionLoaded: StateFlow<Boolean> = _persistedSessionLoaded.asStateFlow()

    private var restoreSession = true

    private val lastPlaybackRevision = AtomicLong(0L)

    @Volatile
    var sessionCredential: ListenTogetherSessionCredential? = null
        private set
    private var storedUsername: String? = null
    var storedRoomCode: String? = null
        private set
    private var wasHost: Boolean = false
    private var sessionStartTime: Long = 0

    @Volatile
    private var pendingAction: PendingAction? = null
    var pendingActionServerUrl: HttpUrl? = null
        private set

    private val wakeLock = ListenTogetherWakeLock(context) { message -> eventLog.log(LogLevel.DEBUG, message) }

    private val roomNotifications = ListenTogetherNotifications(context)
    val moderation = ListenTogetherHostModeration(
        context = context,
        isHost = { _role.value == RoomRole.HOST },
        isGuest = { _role.value == RoomRole.GUEST },
        send = sendMessage,
        pendingJoinRequests = _pendingJoinRequests,
        pendingSuggestions = _pendingSuggestions,
        roomNotifications = roomNotifications,
        eventLog = eventLog,
        isBlocked = ::isUserBlocked,
        emitEvent = emitEvent,
    )

    fun loadPersistedSession() {
        try {
            restorePersistedSession()
        } catch (e: Exception) {
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_failed_to_load_persisted_session, e.message)
        }

        sessionPreferences.loadBlockedUsernames { error ->
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_failed_to_load_blocked_usernames, error.message)
        }

        migrateListenTogetherServerUrl(context, eventLog, ListenTogetherServers.defaultServerUrl)

        _persistedSessionLoaded.value = true
    }

    private fun restorePersistedSession() {
        synchronized(monitor) {
            if (!restoreSession) {
                eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_skipping_persisted_session_restore, eventLog.logDetail(R.string.listen_together_log_detail_restore_superseded))
                return
            }
            val session = sessionPreferences.read()
            if (session.token.isEmpty()) return
            val age = System.currentTimeMillis() - session.timestamp
            if (session.roomCode.isEmpty() || age >= SESSION_GRACE_PERIOD_MS) {
                eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_session_expired, eventLog.logDetail(R.string.listen_together_log_detail_session_age, age))
                clearPersistedSession()
                return
            }
            // Older records contain no evidence tying their token to the current setting.
            val serverUrl = session.serverUrl ?: return
            sessionCredential = ListenTogetherSessionCredential(session.token, serverUrl)
            storedRoomCode = session.roomCode
            _userId.value = session.userId.ifEmpty { null }
            wasHost = session.isHost
            sessionStartTime = session.timestamp
            eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_loaded_persisted_session, eventLog.logDetail(R.string.listen_together_log_detail_room_and_host, session.roomCode, session.isHost))
        }
    }

    private fun savePersistedSession() {
        try {
            val credential = sessionCredential ?: return
            sessionPreferences.save(
                token = credential.token,
                roomCode = storedRoomCode.orEmpty(),
                userId = _userId.value.orEmpty(),
                isHost = wasHost,
                timestamp = sessionStartTime,
                serverUrl = credential.serverUrl,
            )
        } catch (e: Exception) {
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_failed_to_save_persisted_session, e.message)
        }
    }

    private fun clearPersistedSession() {
        try {
            sessionPreferences.clear()
        } catch (e: Exception) {
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_failed_to_clear_persisted_session, e.message)
        }
    }

    fun hasReconnectWork(): Boolean = sessionCredential != null || _roomState.value != null || pendingAction != null

    fun clearPendingAction() {
        pendingAction = null
        pendingActionServerUrl = null
    }

    fun clearPendingJoinRequests() {
        _pendingJoinRequests.value = emptyList()
    }

    fun acquireWakeLock() = wakeLock.acquire()

    fun releaseWakeLock() = wakeLock.release()

    fun resetPlaybackRevision() {
        lastPlaybackRevision.set(0L)
    }

    fun executePendingAction() {
        val action = pendingAction ?: return
        clearPendingAction()

        sendRoomAction(action, queued = true)
    }

    private fun sendRoomAction(action: PendingAction, queued: Boolean) {
        when (action) {
            is PendingAction.CreateRoom -> {
                if (queued) eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_executing_pending_create_room, action.username)
                sendMessage(MessageTypes.CREATE_ROOM, CreateRoomPayload(action.username))
            }
            is PendingAction.JoinRoom -> {
                if (queued) eventLog.log(
                    LogLevel.INFO,
                    R.string.listen_together_log_event_executing_pending_join_room,
                    eventLog.logDetail(R.string.listen_together_log_detail_pending_join, action.roomCode, action.username),
                )
                sendMessage(MessageTypes.JOIN_ROOM, JoinRoomPayload(action.roomCode.uppercase(), action.username))
            }
        }
    }

    fun submitRoomAction(
        action: PendingAction,
        username: String,
        connection: ListenTogetherConnection,
        serverUrl: HttpUrl? = connection.configuredServerUrl(),
    ) {
        synchronized(monitor) {
            if (serverUrl == null) {
                connection.reportConnectionError(R.string.listen_together_invalid_server_address)
                return
            }
            restoreSession = false
            lastPlaybackRevision.set(0L)
            // The new action must win over a pending persisted-session restore.
            clearPersistedSession()
            sessionCredential = null
            storedRoomCode = null
            wasHost = false
            storedUsername = username

            if (connection.canSendRoomAction(serverUrl)) {
                sendRoomAction(action, queued = false)
                return
            }
            val waitingMessage = when (action) {
                is PendingAction.CreateRoom -> R.string.listen_together_log_event_not_connected_queueing_create_room_action
                is PendingAction.JoinRoom -> R.string.listen_together_log_event_not_connected_queueing_join_room_action
            }
            eventLog.log(LogLevel.INFO, waitingMessage)
            pendingAction = action
            pendingActionServerUrl = serverUrl
            connection.connectForRoomAction(serverUrl)
        }
    }

    fun clearAfterDisconnect() {
        clearRoomState()
        clearPersistedSession()
    }

    private fun clearRoomState() {
        restoreSession = false
        sessionCredential = null
        storedRoomCode = null
        storedUsername = null
        clearPendingAction()
        _roomState.value = null
        _role.value = RoomRole.NONE
        _userId.value = null
        _pendingJoinRequests.value = emptyList()
    }

    fun clearAfterFailedConnection() {
        clearPendingAction()
        storedRoomCode = null
        storedUsername = null
        _roomState.value = null
        _role.value = RoomRole.NONE
        clearPersistedSession()
    }

    fun leaveRoom() {
        synchronized(monitor) {
            sendMessage(MessageTypes.LEAVE_ROOM, null)

            clearRoomState()
            resetPlaybackRevision()
            clearPersistedSession()
            wakeLock.release()
        }
    }

    private fun acceptPlaybackRevision(revision: Long): Boolean {
        if (revision <= 0L) return true
        while (true) {
            val current = lastPlaybackRevision.get()
            if (revision < current) return false
            if (revision == current || lastPlaybackRevision.compareAndSet(current, revision)) return true
        }
    }

    /** Block a user permanently. Prevents their join requests and suggestions from appearing. */
    fun blockUser(username: String) = blockedUsers.blockUser(username, ::removeBlockedRequests)

    private fun removeBlockedRequests() {
        _pendingJoinRequests.value =
            _pendingJoinRequests.value.filter { it.username !in blockedUsernames.value }
        _pendingSuggestions.value =
            _pendingSuggestions.value.filter { it.fromUsername !in blockedUsernames.value }
    }

    /** Unblock a previously blocked user */
    fun unblockUser(username: String) = blockedUsers.unblockUser(username)

    /** Check if a user is blocked */
    fun isUserBlocked(username: String): Boolean = blockedUsers.isUserBlocked(username)

    /** Get current session age in milliseconds */
    fun getSessionAge(): Long =
        if (sessionStartTime > 0) {
            System.currentTimeMillis() - sessionStartTime
        } else {
            0L
        }

    fun roomCreated(payload: RoomCreatedPayload, serverUrl: HttpUrl) {
        _userId.value = payload.userId
        _role.value = RoomRole.HOST
        lastPlaybackRevision.set(0L)
        sessionCredential = ListenTogetherSessionCredential(payload.sessionToken, serverUrl)
        storedRoomCode = payload.roomCode
        wasHost = true
        sessionStartTime = System.currentTimeMillis()

        _roomState.value =
            RoomState(
                roomCode = payload.roomCode,
                hostId = payload.userId,
                users = listOf(UserInfo(payload.userId, storedUsername ?: "", true)),
                isPlaying = false,
                position = 0,
                lastUpdate = System.currentTimeMillis(),
                volume = 1f,
            )

        savePersistedSession()

        wakeLock.acquire() // Keep connection alive while in room
        eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_room_created, eventLog.logDetail(R.string.listen_together_log_detail_room_code, payload.roomCode))
        emitEvent(ListenTogetherEvent.RoomCreated(payload.roomCode, payload.userId))
        // App custom toast (info variant, app pattern) for room creation so the host sees it regardless of UI
        Toaster.i(R.string.listen_together_room_created, payload.roomCode)
    }

    fun joinApproved(payload: JoinApprovedPayload, serverUrl: HttpUrl) {
        _userId.value = payload.userId
        _role.value = RoomRole.GUEST
        sessionCredential = ListenTogetherSessionCredential(payload.sessionToken, serverUrl)
        storedRoomCode = payload.roomCode
        wasHost = false
        sessionStartTime = System.currentTimeMillis()

        _roomState.value = payload.state
        lastPlaybackRevision.set(payload.state.revision)

        savePersistedSession()

        wakeLock.acquire() // Keep connection alive while in room
        eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_joined_room, eventLog.logDetail(R.string.listen_together_log_detail_room_code, payload.roomCode))
        emitEvent(ListenTogetherEvent.JoinApproved(payload.roomCode, payload.userId, payload.state))
    }

    fun userJoined(payload: UserJoinedPayload) {
        _roomState.memberJoined(
            payload, _pendingJoinRequests, roomNotifications::cancelJoinRequest, eventLog, emitEvent,
        )
    }

    fun userLeft(payload: UserLeftPayload) {
        _roomState.memberLeft(payload, eventLog, emitEvent)
    }

    fun hostChanged(payload: HostChangedPayload) {
        _roomState.update { room ->
            room?.copy(
                hostId = payload.newHostId,
                users = room.users.map { it.copy(isHost = it.userId == payload.newHostId) },
            )
        }
        if (payload.newHostId == _userId.value) {
            _role.value = RoomRole.HOST
        } else if (_role.value == RoomRole.HOST) {
            // Lost host role
            _role.value = RoomRole.GUEST
        }
        eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_host_changed, eventLog.logDetail(R.string.listen_together_log_detail_new_host, payload.newHostName))
        emitEvent(ListenTogetherEvent.HostChanged(payload.newHostId, payload.newHostName))
    }

    fun kicked(payload: KickedPayload) {
        eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_kicked_from_room, eventLog.logReason(payload.reason))
        wakeLock.release() // Release wake lock when kicked
        sessionCredential = null
        clearPersistedSession()
        _roomState.value = null
        _role.value = RoomRole.NONE
        lastPlaybackRevision.set(0L)
        emitEvent(ListenTogetherEvent.Kicked(payload.reason))
    }

    fun sessionNotFound(serverUrl: HttpUrl, connection: ListenTogetherConnection) {
        // Clear stale room state immediately - server no longer recognizes the session
        _roomState.value = null
        _role.value = RoomRole.NONE
        _pendingJoinRequests.value = emptyList()

        // Session expired on server, try to rejoin the room
        val roomCode = storedRoomCode
        val username = storedUsername
        if (roomCode != null && username != null && !wasHost) {
            eventLog.log(
                LogLevel.WARNING,
                R.string.listen_together_log_event_session_expired_on_server,
                eventLog.logDetail(R.string.listen_together_log_detail_rejoin_room, storedRoomCode),
            )
            // Try rejoining as a guest
            scope.launch {
                delay(500) // Small delay before rejoin attempt
                synchronized(monitor) {
                    if (connection.isConnectedTo(serverUrl) && sessionCredential?.serverUrl == serverUrl) {
                        submitRoomAction(PendingAction.JoinRoom(roomCode, username), username, connection, serverUrl)
                    }
                }
            }
        } else if (storedRoomCode != null && storedUsername != null) {
            // Host session expired - would need to create new room
            eventLog.log(
                LogLevel.WARNING,
                R.string.listen_together_log_event_host_session_expired,
                eventLog.logDetail(R.string.listen_together_log_detail_rejoin_manual, storedRoomCode),
            )
            clearPersistedSession()
            sessionCredential = null
        } else {
            clearPersistedSession()
            sessionCredential = null
        }
    }

    fun reconnected(payload: ReconnectedPayload, serverUrl: HttpUrl, connection: ListenTogetherConnection) {
        if (sessionCredential?.serverUrl != serverUrl) return
        _userId.value = payload.userId
        _role.value = if (payload.isHost) RoomRole.HOST else RoomRole.GUEST
        _roomState.value = payload.state
        lastPlaybackRevision.set(payload.state.revision)

        // Update persisted session info
        wasHost = payload.isHost
        sessionStartTime = System.currentTimeMillis()
        savePersistedSession()

        // Reset reconnection attempts on successful reconnection
        connection.resetReconnectAttempts()

        wakeLock.acquire() // Re-acquire wake lock after reconnection
        eventLog.log(
            LogLevel.INFO,
            R.string.listen_together_log_event_successfully_reconnected_to_room,
            eventLog.logDetail(R.string.listen_together_log_detail_reconnected_session, payload.roomCode, payload.isHost, connection.reconnectAttempts),
        )
        emitEvent(ListenTogetherEvent.Reconnected(payload.roomCode, payload.userId, payload.state, payload.isHost))
    }

    fun userReconnected(payload: UserReconnectedPayload) {
        _roomState.memberReconnected(payload, eventLog, emitEvent)
    }

    fun userDisconnected(payload: UserDisconnectedPayload) {
        _roomState.memberDisconnected(payload, eventLog, emitEvent)
    }
}
