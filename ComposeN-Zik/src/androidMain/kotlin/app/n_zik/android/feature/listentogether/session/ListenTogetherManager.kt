@file:JvmName("ListenTogetherManagerKt")
@file:JvmMultifileClass

// Ported from Metrolist (GPL-3.0, https://github.com/MetrolistGroup/Metrolist).
package app.n_zik.android.feature.listentogether.session

import app.n_zik.android.feature.listentogether.session.playback.host.ListenTogetherHostPlayback
import app.n_zik.android.feature.listentogether.session.playback.host.ListenTogetherHostVolume
import app.n_zik.android.feature.listentogether.session.playback.guest.ListenTogetherGuestPlayback
import app.n_zik.android.feature.listentogether.session.playback.guest.listenTogetherLocalTrackId
import app.n_zik.android.feature.listentogether.session.room.ListenTogetherRoomFeedback
import app.n_zik.android.feature.listentogether.session.room.ListenTogetherRoomObservers

import android.content.Context
import kotlinx.coroutines.flow.StateFlow
import timber.log.Timber

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.feature.listentogether.session.transport.ConnectionState
import app.n_zik.android.feature.listentogether.session.transport.JoinRequestPayload
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherEvent
import app.n_zik.android.feature.listentogether.session.transport.LogEntry
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActions
import app.n_zik.android.feature.listentogether.session.transport.RoomRole
import app.n_zik.android.feature.listentogether.session.transport.RoomState
import app.n_zik.android.feature.listentogether.session.transport.SuggestionReceivedPayload
import app.n_zik.android.feature.listentogether.session.transport.TrackInfo
import app.n_zik.android.feature.listentogether.session.transport.currentTrackOrNull
import app.n_zik.android.feature.listentogether.session.transport.waitingFor

/**
 * Manager that bridges the Listen Together WebSocket client with the music player.
 * Handles syncing playback actions between connected users.
 *
 * Instantiated with [ListenTogetherClient] + application context (no DI framework in N-Zik);
 * see [app.n_zik.android.MainApplication].
 */
class ListenTogetherManager(
    private val client: ListenTogetherClient,
    private val context: Context,
) {
    companion object {
        private const val TAG = "ListenTogetherManager"

        /** Persisted "Sync volume" setting key (guests apply the host's volume); defaults ON. */
        const val PREF_SYNC_HOST_VOLUME = "listen_together_sync_volume"

        /**
         * Single instance (Metrolist `getInstance`/`setInstance` pattern — N-Zik has no DI
         * framework). Created in [app.n_zik.android.MainApplication]; read from the room
         * screen and the settings card.
         */
        private var instance: ListenTogetherManager? = null

        fun getInstance(): ListenTogetherManager? = instance

        internal fun setInstance(manager: ListenTogetherManager) {
            instance = manager
        }
    }

    init {
        setInstance(this)
    }

    private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.UI)

    private val hostVolume = ListenTogetherHostVolume(context)

    /** Reflects the persisted host volume sync setting for the settings card and room menu. */
    val syncHostVolumeEnabled = hostVolume.enabled

    internal fun refreshSyncHostVolumePreference() = hostVolume.refresh()

    /** Persists whether guests should apply the host volume. */
    fun setSyncHostVolumeEnabled(enabled: Boolean) = hostVolume.setEnabled(enabled)

    // Expose client state
    val connectionState: StateFlow<ConnectionState> = client.connectionState
    val roomState: StateFlow<RoomState?> = client.roomState
    val role: StateFlow<RoomRole> = client.role
    val userId: StateFlow<String?> = client.userId
    val pendingJoinRequests: StateFlow<List<JoinRequestPayload>> = client.pendingJoinRequests
    val logs: StateFlow<List<LogEntry>> = client.logs
    val events = client.events
    val blockedUsernames: StateFlow<Set<String>> = client.blockedUsernames
    val pendingSuggestions: StateFlow<List<SuggestionReceivedPayload>> = client.pendingSuggestions

    val isInRoom: Boolean get() = client.isInRoom
    val isHost: Boolean get() = client.isHost
    val hasPersistedSession: Boolean get() = client.hasPersistedSession

    private val guestPlayback = ListenTogetherGuestPlayback(scope, client, roomState, syncHostVolumeEnabled)
    private val hostPlayback = ListenTogetherHostPlayback(
        scope = scope,
        client = client,
        isSyncing = { guestPlayback.isSyncing },
        localTrackId = ::listenTogetherLocalTrackId,
        syncHostVolumeEnabled = { syncHostVolumeEnabled.value },
    )
    private val roomObservers = ListenTogetherRoomObservers(
        scope = scope,
        client = client,
        hostPlayback = hostPlayback,
        onEvent = ::handleEvent,
        clearGuestLocalPause = guestPlayback::clearLocalPause,
    )
    private val roomFeedback = ListenTogetherRoomFeedback(
        hostPlayback = hostPlayback,
        isHost = { isHost },
        isInRoom = { isInRoom },
        userId = { userId.value },
        cleanup = ::cleanup,
        applyReconnectSnapshot = { state -> guestPlayback.applyJoinedRoomState(state, bypassBuffer = true) },
    )

    /**
     * Initialize event collection. Should be called once at app start (main thread).
     * Binds the player bridge, wires up event/role/guest-lock collectors, and
     * auto-reconnects to a fresh persisted session once loading completes.
     */
    fun initialize() {
        Timber.tag(TAG).d("Initializing ListenTogetherManager")

        // Bind the shared player service (the manager drives playback only through the bridge)
        ListenTogetherPlayerBridge.ensureBound(context)

        roomObservers.start()
    }

    private fun handleEvent(event: ListenTogetherEvent) {
        when (event) {
            is ListenTogetherEvent.Connected -> {
                Timber.tag(TAG).d("Connected to server with userId: ${event.userId}")
            }

            is ListenTogetherEvent.RoomCreated -> {
                Timber.tag(TAG).d("Room created: ${event.roomCode}")
                hostPlayback.onRoomCreated()
            }

            is ListenTogetherEvent.JoinApproved -> {
                Timber.tag(TAG).d("Join approved for room: ${event.roomCode}")
                guestPlayback.applyJoinedRoomState(event.state, bypassBuffer = false)
            }

            is ListenTogetherEvent.PlaybackSync -> {
                Timber.tag(TAG).d("PlaybackSync received: ${event.action.action}")
                // Guests handle all sync actions. Host should also apply queue ops.
                val actionType = event.action.action
                val isQueueOp =
                    actionType == PlaybackActions.QUEUE_ADD ||
                        actionType == PlaybackActions.QUEUE_REMOVE ||
                        actionType == PlaybackActions.QUEUE_CLEAR
                if (!isHost || isQueueOp) {
                    guestPlayback.handlePlaybackSync(event.action)
                }
            }

            is ListenTogetherEvent.UserJoined -> {
                Timber.tag(TAG).d("[SYNC] User joined: ${event.username}")
            }

            is ListenTogetherEvent.BufferWait -> {
                Timber.tag(TAG).d("BufferWait: waiting for ${event.waitingFor.size} users")
            }

            is ListenTogetherEvent.BufferComplete -> {
                Timber.tag(TAG).d("BufferComplete for track: ${event.trackId}")
                guestPlayback.onBufferComplete(event.trackId)
            }

            is ListenTogetherEvent.SyncStateReceived -> {
                Timber
                    .tag(
                        TAG,
                    ).d(
                        "SyncStateReceived: playing=${event.state.isPlaying}, pos=${event.state.position}, track=${event.state.currentTrackOrNull?.id}",
                    )
                guestPlayback.onSyncStateReceived(event.state)
            }

            else -> roomFeedback.handle(event)
        }
    }

    private fun cleanup() {
        listenTogetherGuestLock.value = false
        guestPlayback.clearLocalPause()
        hostPlayback.unregisterListener()
        hostPlayback.stopQueueSyncObservation()
        hostPlayback.stopHeartbeat()
        guestPlayback.cancelDriftCorrection()
        hostPlayback.resetPublishedTrack()
        guestPlayback.resetBuffering()
        roomObservers.resetRole()
        guestPlayback.resetRoomSync()
    }

    // Public API for host actions

    /**
     * Connect to the Listen Together server
     */
    fun connect() {
        Timber.tag(TAG).d("Connecting to server")
        client.connect()
    }

    /**
     * Disconnect from the server
     */
    fun disconnect() {
        Timber.tag(TAG).d("Disconnecting from server")
        cleanup()
        client.disconnect()
    }

    /**
     * Create a new room
     */
    fun createRoom(username: String) {
        Timber.tag(TAG).d("Creating room")
        client.createRoom(username)
    }

    /**
     * Join an existing room
     */
    fun joinRoom(
        roomCode: String,
        username: String,
    ) {
        Timber.tag(TAG).d("Joining room")
        client.joinRoom(roomCode, username)
    }

    /**
     * Leave the current room
     */
    fun leaveRoom() {
        Timber.tag(TAG).d("Leaving room")
        cleanup()
        client.leaveRoom()
    }

    /**
     * Approve a join request
     */
    fun approveJoin(userId: String) = client.approveJoin(userId)

    /**
     * Reject a join request
     */
    fun rejectJoin(
        userId: String,
        reason: String? = null,
    ) = client.rejectJoin(userId, reason)

    /**
     * Kick a user
     */
    fun kickUser(
        userId: String,
        reason: String? = null,
    ) = client.kickUser(userId, reason)

    /**
     * Block a user permanently (internal list)
     */
    fun blockUser(username: String) = client.blockUser(username)

    /**
     * Unblock a previously blocked user
     */
    fun unblockUser(username: String) = client.unblockUser(username)

    /**
     * Transfer host role to another user
     */
    fun transferHost(newHostId: String) = client.transferHost(newHostId)

    /**
     * Guest play/pause intent, wired by the player service from
     * [ListenTogetherGuestGuardPlayer.onGuestPlayPause] (only the guest's own taps reach the
     * guarded facade — host sync mutates the raw player directly). Play: the guest resyncs to
     * the host's position ([requestSync]). Pause: the local pause is remembered so host PLAY /
     * track changes do not resume the guest until they press play again
     * (spec-listen-together-guest-lock-hardening).
     */
    fun guestPlayPause(playWhenReady: Boolean) = guestPlayback.recordLocalPlayPause(playWhenReady)

    /** Request sync state from server (for guests to re-sync); call this when a guest presses play/pause to sync with host. */
    fun requestSync() = guestPlayback.requestSync()

    /**
     * Clear logs
     */
    fun clearLogs() = client.clearLogs()

    // Suggestions API

    /**
     * Suggest the given track to the host (guest only)
     */
    fun suggestTrack(track: TrackInfo): Boolean = client.suggestTrack(track)

    /**
     * Approve a suggestion (host only)
     */
    fun approveSuggestion(suggestionId: String) = client.approveSuggestion(suggestionId)

    /**
     * Reject a suggestion (host only)
     */
    fun rejectSuggestion(
        suggestionId: String,
        reason: String? = null,
    ) = client.rejectSuggestion(suggestionId, reason)

    /**
     * Force reconnection to server (for manual recovery)
     */
    fun forceReconnect() {
        Timber.tag(TAG).d("Forcing reconnection")
        client.forceReconnect()
    }

    /**
     * Get persisted room code if available
     */
    fun getPersistedRoomCode(): String? = client.getPersistedRoomCode()

    /**
     * Get current session age
     */
    fun getSessionAge(): Long = client.getSessionAge()
}
