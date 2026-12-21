// Ported from Metrolist (GPL-3.0, https://github.com/MetrolistGroup/Metrolist).
package app.n_zik.android.feature.listentogether.session.room

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherEvent
import app.n_zik.android.feature.listentogether.session.transport.RoomRole
import app.n_zik.android.feature.listentogether.session.playback.isGuestLockedForPlayback
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.feature.listentogether.session.playback.host.ListenTogetherHostPlayback

private const val TAG = "ListenTogetherManager"

internal class ListenTogetherRoomObservers(
    private val scope: CoroutineScope,
    private val client: ListenTogetherClient,
    private val hostPlayback: ListenTogetherHostPlayback,
    private val onEvent: (ListenTogetherEvent) -> Unit,
    private val clearGuestLocalPause: () -> Unit,
) {
    private var eventCollectorJob: Job? = null
    private var guestLockJob: Job? = null
    private var lastRole = RoomRole.NONE

    fun resetRole() {
        lastRole = RoomRole.NONE
    }

    fun start() {
        eventCollectorJob?.cancel()
        eventCollectorJob =
            scope.launch {
                client.events.collect { event ->
                    try {
                        Timber.tag(TAG).d("Received event: $event")
                        onEvent(event)
                    } catch (e: Exception) {
                        Timber.tag(TAG).e(e, "Error handling event: $event")
                    }
                }
            }

        scope.launch {
            client.role.collect { newRole ->
                try {
                    val previousRole = lastRole
                    lastRole = newRole

                    val wasHost = previousRole == RoomRole.HOST
                    // A host handover ends the previous guest's local pause intent.
                    if (client.isInRoom && newRole != previousRole) clearGuestLocalPause()
                    if (newRole == RoomRole.HOST && !wasHost) {
                        if (client.isInRoom) {
                            Timber.tag(TAG).d("Role changed to HOST, starting sync services")
                            hostPlayback.startQueueSyncObservation()
                            hostPlayback.startHeartbeat()
                            hostPlayback.registerListener("Failed to add player listener on role change")
                        }
                    } else if (newRole != RoomRole.HOST && wasHost) {
                        Timber.tag(TAG).d("Role changed from HOST, stopping sync services")
                        hostPlayback.stopQueueSyncObservation()
                        hostPlayback.stopHeartbeat()
                    }
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Error in role change handler")
                }
            }
        }

        guestLockJob?.cancel()
        guestLockJob =
            scope.launch {
                combine(client.role, client.roomState) { roomRole, state ->
                    isGuestLockedForPlayback(state != null, roomRole == RoomRole.HOST)
                }
                    .distinctUntilChanged()
                    .collect { locked ->
                        listenTogetherGuestLock.value = locked
                    }
            }

        scope.launch {
            client.persistedSessionLoaded.collect { loaded ->
                if (!loaded) return@collect
                if (client.hasPersistedSession && !client.isInRoom) {
                    Timber.tag(TAG).d("Auto-reconnecting to persisted session")
                    client.connect()
                }
            }
        }
    }
}
