// Metrolist Project (C) 2026, licensed under GPL-3.0. See git history for contributors.

package app.n_zik.android.listentogether.transport

import android.content.Context
import androidx.annotation.StringRes
import com.google.protobuf.MessageLite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.runtime.appTextResources
import app.n_zik.android.core.settings.DataStoreUtils
import app.n_zik.android.listentogether.ConnectionState
import app.n_zik.android.listentogether.ListenTogetherClient
import app.n_zik.android.listentogether.ListenTogetherEvent
import app.n_zik.android.listentogether.ListenTogetherServers
import app.n_zik.android.listentogether.LogLevel
import app.n_zik.android.listentogether.MessageCodec
import app.n_zik.android.listentogether.MessageTypes
import app.n_zik.android.listentogether.PongPayload
import app.n_zik.android.listentogether.ReconnectPayload
import app.n_zik.android.listentogether.room.ListenTogetherRoomSession

/** Owns the current socket, its endpoint and its retry state. */
internal class ListenTogetherConnection(
    private val context: Context,
    // The client monitor also serializes wire-driven room changes and local room actions.
    private val monitor: Any,
    private val scope: CoroutineScope,
    private val socketFactory: WebSocket.Factory,
    private val codec: MessageCodec,
    private val eventLog: ListenTogetherLog,
    private val room: ListenTogetherRoomSession,
    private val receiveMessage: (ByteArray, HttpUrl, ListenTogetherConnection) -> Unit,
    private val emitEvent: (ListenTogetherEvent) -> Unit,
) {
    private companion object {
        const val TAG = "ListenTogether"
        const val MAX_RECONNECT_ATTEMPTS = 15
    }

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val state: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val connectionClock = ListenTogetherConnectionClock(scope)

    @Volatile
    private var webSocket: WebSocket? = null
    private var connectionRequestUrl: HttpUrl? = null
    private var connectedServerUrl: HttpUrl? = null
    var reconnectAttempts = 0
        private set

    // Network connectivity monitoring
    private var isNetworkAvailable =
        try {
            NetworkQualityHelper.isNetworkConnected(context)
        } catch (e: Exception) {
            true
        }

    /** Observe network changes to trigger reconnections */
    fun observeNetworkChanges() {
        scope.launch {
            try {
                NetworkQualityHelper.observeConnection(context).collect { available: Boolean ->
                    val previous = isNetworkAvailable
                    isNetworkAvailable = available

                    if (available && !previous) {
                        eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_network_restored_checking_if_reconnection_needed)
                        // Reset attempts when network is restored to allow a fresh set of retries
                        if (_connectionState.value == ConnectionState.ERROR ||
                            _connectionState.value == ConnectionState.DISCONNECTED
                        ) {
                            if (room.hasReconnectWork()) {
                                eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_network_restored_triggering_reconnection)
                                reconnectAttempts = 0 // Reset attempts for a fresh start
                                connect()
                            }
                        }
                    } else if (!available && previous) {
                        eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_network_lost)
                    }
                }
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Error observing network changes")
            }
        }
    }

    /** Stable User-Agent for the Listen Together server: every build variant (debug / foss / dev) reports the release package name, so a server-side UA allowlist only needs the single entry `com.nevar.nzik`. */
    private fun userAgent(): String =
        context.packageName
            .removeSuffix(".debug")
            .removeSuffix(".foss")
            .removeSuffix(".dev")

    fun configuredServerUrl(): HttpUrl? {
        val configuredUrl = DataStoreUtils.getString(context, ListenTogetherClient.PREF_SERVER_URL, ListenTogetherServers.defaultServerUrl)
        return ListenTogetherServers.connectionUrl(configuredUrl)
    }

    fun connect() {
        synchronized(monitor) {
            if (_connectionState.value == ConnectionState.CONNECTED ||
                _connectionState.value == ConnectionState.CONNECTING
            ) {
                eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_already_connected_or_connecting)
                return
            }

            val serverUrl = room.sessionCredential?.serverUrl ?: room.pendingActionServerUrl ?: configuredServerUrl()
            if (serverUrl == null) {
                reportConnectionError(R.string.listen_together_invalid_server_address)
                return
            }

            connectionRequestUrl = serverUrl
            connectionClock.reset()
            eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_connecting_to_server, serverUrl.redact())

            val request =
                Request
                    .Builder()
                    .url(serverUrl)
                    .header("User-Agent", userAgent())
                    .build()

            _connectionState.value = ConnectionState.CONNECTING
            webSocket = socketFactory.newWebSocket(request, createSocketListener())
        }
    }

    private fun createSocketListener(): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(
            webSocket: WebSocket,
            response: Response,
        ): Unit = synchronized(monitor) {
            if (webSocket !== this@ListenTogetherConnection.webSocket) return@synchronized
            val serverUrl = response.request.url
            val credential = room.sessionCredential
            val resumeToken = credential?.tokenFor(serverUrl)
            if (credential != null && resumeToken == null) {
                reportConnectionError(R.string.listen_together_session_server_changed)
                return@synchronized
            }
            connectedServerUrl = serverUrl
            eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_connected_to_server)
            _connectionState.value = ConnectionState.CONNECTED
            reconnectAttempts = 0
            connectionClock.startPings(
                sendPing = { sendMessage(MessageTypes.PING, it) },
                refreshWakeLock = room::acquireWakeLock,
            )

            if (resumeToken != null) {
                eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_attempting_to_reconnect_to_previous_session, eventLog.logDetail(R.string.listen_together_log_detail_room, room.storedRoomCode))
                sendMessage(MessageTypes.RECONNECT, ReconnectPayload(resumeToken), webSocket)
            } else {
                // Execute any pending action
                room.executePendingAction()
            }
        }

        override fun onMessage(
            webSocket: WebSocket,
            bytes: ByteString,
        ) = synchronized(monitor) {
            if (webSocket !== this@ListenTogetherConnection.webSocket) return@synchronized
            // Handle binary protobuf messages
            receiveMessage(bytes.toByteArray(), connectedServerUrl ?: return@synchronized, this@ListenTogetherConnection)
        }

        override fun onClosing(
            webSocket: WebSocket,
            code: Int,
            reason: String,
        ) = synchronized(monitor) {
            if (webSocket !== this@ListenTogetherConnection.webSocket) return@synchronized
            eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_server_closing_connection, eventLog.logDetail(R.string.listen_together_log_detail_close_code_reason, code, reason))
            webSocket.close(1000, null)
            Unit
        }

        override fun onClosed(
            webSocket: WebSocket,
            code: Int,
            reason: String,
        ) = synchronized(monitor) {
            if (webSocket !== this@ListenTogetherConnection.webSocket) return@synchronized
            clearConnection()
            eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_connection_closed, eventLog.logDetail(R.string.listen_together_log_detail_close_code_reason, code, reason))
            handleDisconnect()
        }

        override fun onFailure(
            webSocket: WebSocket,
            t: Throwable,
            response: Response?,
        ) = synchronized(monitor) {
            if (webSocket !== this@ListenTogetherConnection.webSocket) return@synchronized
            clearConnection()
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_connection_failure, t.message)
            handleConnectionFailure(t)
        }
    }

    fun reportConnectionError(@StringRes reason: Int) {
        clearConnection()?.cancel()
        connectionClock.stopPings()
        room.clearPendingAction()
        _connectionState.value = ConnectionState.ERROR
        val message = appTextResources().getString(reason)
        eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_connection_failure, message)
        emitEvent(ListenTogetherEvent.ConnectionError(message, isServerConfigurationError = true))
    }

    private fun clearConnection(): WebSocket? {
        val socket = webSocket
        webSocket = null
        connectionRequestUrl = null
        connectedServerUrl = null
        return socket
    }

    fun canSendRoomAction(serverUrl: HttpUrl): Boolean =
        _connectionState.value == ConnectionState.CONNECTED &&
            (connectionRequestUrl == serverUrl || connectedServerUrl == serverUrl)

    fun isConnectedTo(serverUrl: HttpUrl): Boolean = connectedServerUrl == serverUrl

    fun connectForRoomAction(serverUrl: HttpUrl) {
        if (webSocket != null && connectionRequestUrl != serverUrl) {
            clearConnection()?.close(1000, "Server selection changed")
            connectionClock.stopPings()
            _connectionState.value = ConnectionState.DISCONNECTED
        }
        if (_connectionState.value == ConnectionState.DISCONNECTED || _connectionState.value == ConnectionState.ERROR) {
            connect()
        }
    }

    fun resetReconnectAttempts() {
        reconnectAttempts = 0
    }

    fun disconnect() {
        synchronized(monitor) {
            eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_disconnecting_from_server)
            room.releaseWakeLock() // Release wake lock when disconnecting
            connectionClock.stopPings()
            connectionClock.reset()
            room.resetPlaybackRevision()
            clearConnection()?.close(1000, "User disconnected")
            _connectionState.value = ConnectionState.DISCONNECTED

            room.clearAfterDisconnect()
            reconnectAttempts = 0

            emitEvent(ListenTogetherEvent.Disconnected)
        }
    }

    fun serverTimeNow(): Long? = connectionClock.now()

    fun positionAtServerTime(
        position: Long,
        effectiveAtServerTime: Long?,
        isPlaying: Boolean,
    ): Long = connectionClock.positionAt(position, effectiveAtServerTime, isPlaying)

    fun recordPong(payload: PongPayload): Boolean = connectionClock.recordPong(payload)

    private fun handleDisconnect() {
        connectionClock.stopPings()
        connectionClock.reset()

        // Don't clear room state - we might reconnect
        // Only update connection state
        _connectionState.value = ConnectionState.DISCONNECTED
        room.clearPendingJoinRequests()

        // If we have a session, try to reconnect
        if (room.sessionCredential != null && room.roomState.value != null) {
            eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_connection_lost_will_attempt_to_reconnect)
            handleConnectionFailure(Exception("Connection lost"))
        } else {
            emitEvent(ListenTogetherEvent.Disconnected)
        }
    }

    private fun handleConnectionFailure(t: Throwable) {
        connectionClock.stopPings()

        // Always try to reconnect if we have a session token or pending action
        val shouldReconnect = room.hasReconnectWork()

        if (!isNetworkAvailable) {
            eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_connection_failure_waiting_for_network, t.message)
            _connectionState.value = ConnectionState.DISCONNECTED
            return
        }

        if (reconnectAttempts < MAX_RECONNECT_ATTEMPTS && shouldReconnect) {
            reconnectAttempts++
            _connectionState.value = ConnectionState.RECONNECTING

            val delayMs = listenTogetherReconnectDelay(reconnectAttempts)
            val delaySeconds = delayMs / 1000

            eventLog.log(
                LogLevel.INFO,
                R.string.listen_together_log_event_attempting_reconnect,
                eventLog.logDetail(R.string.listen_together_log_detail_reconnect_attempt, reconnectAttempts, MAX_RECONNECT_ATTEMPTS, delaySeconds, t.message),
            )

            emitEvent(ListenTogetherEvent.Reconnecting(reconnectAttempts, MAX_RECONNECT_ATTEMPTS))
            scope.launch {
                delay(delayMs)

                // Check if we're still supposed to be reconnecting
                if (_connectionState.value == ConnectionState.RECONNECTING || _connectionState.value == ConnectionState.DISCONNECTED) {
                    eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_reconnecting_after_backoff, eventLog.logDetail(R.string.listen_together_log_detail_reconnect_delay, delaySeconds))
                    connect()
                }
            }
        } else {
            _connectionState.value = ConnectionState.ERROR

            // If we had a session, notify user but keep session data for manual retry
            if (room.sessionCredential != null) {
                eventLog.log(
                    LogLevel.ERROR,
                    R.string.listen_together_log_event_reconnection_failed,
                    eventLog.logDetail(R.string.listen_together_log_detail_reconnect_manual),
                )
                emitEvent(
                    ListenTogetherEvent.ConnectionError(
                        "Connection failed after $MAX_RECONNECT_ATTEMPTS attempts. ${t.message ?: "Unknown error"}",
                    ),
                )
            } else {
                room.clearAfterFailedConnection()

                emitEvent(ListenTogetherEvent.ConnectionError(t.message ?: "Unknown error"))
            }
        }
    }

    fun sendMessage(
        type: String,
        payload: MessageLite?,
        socket: WebSocket? = webSocket,
    ): Boolean = try {
        val data = codec.encode(type, payload)
        eventLog.log(LogLevel.DEBUG, R.string.listen_together_log_event_sending_message, eventLog.logDetail(R.string.listen_together_log_detail_protobuf_type, type))

        val success = socket?.send(ByteString.of(*data)) == true
        if (!success) {
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_failed_to_send_message, type)
        }
        success
    } catch (e: Exception) {
        eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_error_encoding_message, eventLog.logDetail(R.string.listen_together_log_detail_type_error, type, e.message))
        false
    }

    fun forceReconnect() {
        synchronized(monitor) {
            eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_forcing_reconnection_to_server)
            reconnectAttempts = 0 // Reset attempts to retry from start
            connectionClock.stopPings()

            if (webSocket != null) {
                try {
                    clearConnection()?.close(1000, "Forcing reconnection")
                } catch (e: Exception) {
                    eventLog.log(LogLevel.DEBUG, R.string.listen_together_log_event_error_closing_websocket, e.message)
                }
            }

            _connectionState.value = ConnectionState.DISCONNECTED

            // Attempt connection with reset backoff
            scope.launch {
                delay(500)
                connect()
            }
        }
    }
}
