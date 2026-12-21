// Metrolist Project (C) 2026, licensed under GPL-3.0. See git history for contributors.

package app.n_zik.android.listentogether

import app.n_zik.android.listentogether.room.ListenTogetherRoomSession
import app.n_zik.android.listentogether.transport.ListenTogetherConnection
import app.n_zik.android.listentogether.transport.ListenTogetherIncomingMessages
import app.n_zik.android.listentogether.transport.ListenTogetherLog

import java.util.concurrent.TimeUnit

import android.content.Context
import com.google.protobuf.MessageLite
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.WebSocket

import app.n_zik.android.R
import app.n_zik.android.core.notifications.ensureStartupNotificationChannel
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.profiles.getActiveProfile

/** Shared Listen Together WebSocket client installed by the application. */
class ListenTogetherClient internal constructor(
    private val context: Context,
    socketFactory: WebSocket.Factory,
) {
    constructor(context: Context) : this(
        context,
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(60, TimeUnit.SECONDS) // Match server ping interval
            .build(),
    )

    companion object {
        // Preference keys (SharedPreferences via DataStoreUtils)
        const val PREF_SERVER_URL = "listen_together_server_url"
        const val PREF_SESSION_TOKEN = "listen_together_session_token"
        const val PREF_ROOM_CODE = "listen_together_room_code"
        const val PREF_USER_ID = "listen_together_user_id"
        const val PREF_IS_HOST = "listen_together_is_host"
        const val PREF_SESSION_TIMESTAMP = "listen_together_session_timestamp"
        const val PREF_AUTO_APPROVAL = "listen_together_auto_approval"
        const val PREF_AUTO_APPROVE_SUGGESTIONS = "listen_together_auto_approve_suggestions"
        const val PREF_BLOCKED_USERS = "listen_together_blocked_users"
        const val PREF_HISTORY = "listen_together_history"

        // Notification constants
        // internal: also the base ID of the per-profile channel set (ProfileNotificationChannels)
        internal const val NOTIFICATION_CHANNEL_ID = "listen_together_channel"
        const val ACTION_APPROVE_JOIN = "app.n_zik.android.LISTEN_TOGETHER_APPROVE_JOIN"
        const val ACTION_REJECT_JOIN = "app.n_zik.android.LISTEN_TOGETHER_REJECT_JOIN"
        const val ACTION_APPROVE_SUGGESTION = "app.n_zik.android.LISTEN_TOGETHER_APPROVE_SUGGESTION"
        const val ACTION_REJECT_SUGGESTION = "app.n_zik.android.LISTEN_TOGETHER_REJECT_SUGGESTION"
        const val EXTRA_USER_ID = "extra_user_id"
        const val EXTRA_SUGGESTION_ID = "extra_suggestion_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        @Volatile
        private var instance: ListenTogetherClient? = null

        fun getInstance(): ListenTogetherClient? = instance

        fun setInstance(client: ListenTogetherClient) {
            instance = client
        }
    }

    // Session restore, socket retries, and event delivery share the application scope.
    private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

    private val eventLog = ListenTogetherLog()

    // Event flow
    private val _events = MutableSharedFlow<ListenTogetherEvent>()
    val events: SharedFlow<ListenTogetherEvent> = _events.asSharedFlow()
    private val eventQueue = Channel<ListenTogetherEvent>(Channel.UNLIMITED)

    // Message codec - uses Protobuf with compression enabled
    private val codec = MessageCodec(true)

    private val room = ListenTogetherRoomSession(
        context = context,
        monitor = this,
        scope = scope,
        eventLog = eventLog,
        emitEvent = ::emitEvent,
        sendMessage = ::sendMessage,
        serverTimeNow = ::serverTimeNow,
    )
    private val incoming = ListenTogetherIncomingMessages(codec, eventLog, room, ::emitEvent)
    private val connection = ListenTogetherConnection(
        context = context,
        monitor = this,
        scope = scope,
        socketFactory = socketFactory,
        codec = codec,
        eventLog = eventLog,
        room = room,
        receiveMessage = incoming::receive,
        emitEvent = ::emitEvent,
    )

    val connectionState: StateFlow<ConnectionState> = connection.state
    val roomState: StateFlow<RoomState?> = room.roomState
    val role: StateFlow<RoomRole> = room.role
    val userId: StateFlow<String?> = room.userId
    val pendingJoinRequests: StateFlow<List<JoinRequestPayload>> = room.pendingJoinRequests
    val pendingSuggestions: StateFlow<List<SuggestionReceivedPayload>> = room.pendingSuggestions
    val blockedUsernames: StateFlow<Set<String>> = room.blockedUsernames
    val logs: StateFlow<List<LogEntry>> = eventLog.logs
    val persistedSessionLoaded: StateFlow<Boolean> = room.persistedSessionLoaded

    init {
        setInstance(this)
        ensureNotificationChannel()
        scope.launch {
            for (event in eventQueue) {
                _events.emit(event)
            }
        }
        scope.launch {
            room.loadPersistedSession()
            connection.observeNetworkChanges()
        }
    }

    private fun emitEvent(event: ListenTogetherEvent) {
        if (eventQueue.trySend(event).isFailure) {
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_failed_to_queue_listen_together_event, event::class.simpleName)
        }
    }

    private fun ensureNotificationChannel() {
        try {
            ensureStartupNotificationChannel(context, NOTIFICATION_CHANNEL_ID, getActiveProfile(context))
        } catch (e: Exception) {
            eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_failed_to_create_notification_channel, e.message)
        }
    }

    private fun sendMessage(type: String, payload: MessageLite?): Boolean = connection.sendMessage(type, payload)

    fun clearLogs() = eventLog.clearLogs()

    /** Connect to the Listen Together server */
    fun connect() = connection.connect()

    /** Disconnect from the server */
    fun disconnect() = connection.disconnect()

    /** Force reconnection to server (useful for manual recovery) */
    fun forceReconnect() = connection.forceReconnect()

    internal fun serverTimeNow(): Long? = connection.serverTimeNow()

    internal fun positionAtServerTime(
        position: Long,
        effectiveAtServerTime: Long?,
        isPlaying: Boolean,
    ): Long = connection.positionAtServerTime(position, effectiveAtServerTime, isPlaying)

    /** Creates a room when the connection can send the request. */
    fun createRoom(username: String) = room.submitRoomAction(PendingAction.CreateRoom(username), username, connection)

    /** Joins a room when the connection can send the request. */
    fun joinRoom(roomCode: String, username: String) =
        room.submitRoomAction(PendingAction.JoinRoom(roomCode, username), username, connection)

    /** Leave the current room */
    fun leaveRoom() = room.leaveRoom()

    /** Approve a join request (host only) */
    fun approveJoin(userId: String): Boolean = room.moderation.approveJoin(userId)

    /** Reject a join request (host only) */
    fun rejectJoin(
        userId: String,
        reason: String? = null,
    ): Boolean = room.moderation.rejectJoin(userId, reason)

    /** Kick a user from the room (host only) */
    fun kickUser(
        userId: String,
        reason: String? = null,
    ): Boolean = room.moderation.kickUser(userId, reason)

    /** Transfer host role to another user (host only) */
    fun transferHost(newHostId: String): Boolean = room.moderation.transferHost(newHostId)

    /** Sends a playback action from the host. */
    fun sendPlaybackAction(
        action: String,
        trackId: String? = null,
        position: Long? = null,
        trackInfo: TrackInfo? = null,
        insertNext: Boolean? = null,
        queue: List<TrackInfo>? = null,
        queueTitle: String? = null,
        volume: Float? = null,
    ) = room.playback.sendAction(action, trackId, position, trackInfo, insertNext, queue, queueTitle, volume)

    /** Signals that buffering is complete for the current track. */
    fun sendBufferReady(trackId: String) = room.playback.sendBufferReady(trackId)

    /** Suggest a track to the host (guest only) */
    fun suggestTrack(trackInfo: TrackInfo): Boolean {
        if (!isInRoom) {
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_cannot_suggest_track, eventLog.logDetail(R.string.listen_together_log_detail_not_in_room))
            return false
        }
        if (role.value == RoomRole.HOST) {
            eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_host_should_not_suggest_tracks)
            return false
        }
        if (connectionState.value != ConnectionState.CONNECTED) return false
        val sent = sendMessage(MessageTypes.SUGGEST_TRACK, SuggestTrackPayload(trackInfo))
        if (sent) Toaster.i(R.string.listen_together_suggestion_sent)
        return sent
    }

    /** Approve a suggestion (host only) */
    fun approveSuggestion(suggestionId: String): Boolean = room.moderation.approveSuggestion(suggestionId)

    /** Reject a suggestion (host only) */
    fun rejectSuggestion(
        suggestionId: String,
        reason: String? = null,
    ): Boolean = room.moderation.rejectSuggestion(suggestionId, reason)

    /** Requests the current playback state for guest re-sync. */
    fun requestSync() = room.playback.requestSync()

    /** Block a user permanently. Prevents their join requests and suggestions from appearing. */
    fun blockUser(username: String) = room.blockUser(username)

    /** Unblock a previously blocked user */
    fun unblockUser(username: String) = room.unblockUser(username)

    /** Check if a user is blocked */
    fun isUserBlocked(username: String): Boolean = room.isUserBlocked(username)

    /** Check if currently in a room */
    val isInRoom: Boolean
        get() = roomState.value != null

    /** Check if current user is host */
    val isHost: Boolean
        get() = role.value == RoomRole.HOST

    /** Check if there's a persisted session available for recovery */
    val hasPersistedSession: Boolean
        get() = room.sessionCredential != null

    /** Get the persisted room code if available */
    fun getPersistedRoomCode(): String? = room.storedRoomCode

    /** Get current session age in milliseconds */
    fun getSessionAge(): Long = room.getSessionAge()
}
