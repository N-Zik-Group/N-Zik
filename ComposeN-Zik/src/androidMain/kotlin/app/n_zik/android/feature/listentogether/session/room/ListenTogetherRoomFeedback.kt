// Ported from Metrolist (GPL-3.0, https://github.com/MetrolistGroup/Metrolist).
package app.n_zik.android.feature.listentogether.session.room

import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.listentogether.session.transport.LISTEN_TOGETHER_BLOCKED_REASON
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherEvent
import app.n_zik.android.feature.listentogether.session.transport.RoomState
import app.n_zik.android.feature.listentogether.session.playback.host.ListenTogetherHostPlayback

private const val TAG = "ListenTogetherManager"

internal class ListenTogetherRoomFeedback(
    private val hostPlayback: ListenTogetherHostPlayback,
    private val isHost: () -> Boolean,
    private val isInRoom: () -> Boolean,
    private val userId: () -> String?,
    private val cleanup: () -> Unit,
    private val applyReconnectSnapshot: (RoomState) -> Unit,
) {
    fun handle(event: ListenTogetherEvent) {
        when (event) {
            is ListenTogetherEvent.Kicked -> {
                Timber.tag(TAG).d("Kicked from room: ${event.reason}")
                val reason = event.reason.trim().takeUnless { it.isEmpty() || it == "Removed by host" }?.let {
                    if (it == LISTEN_TOGETHER_BLOCKED_REASON) {
                        appTextResources().getString(R.string.listen_together_user_blocked_by_host)
                    } else {
                        it
                    }
                }
                if (reason != null) {
                    Toaster.e(R.string.listen_together_kicked_reason, reason)
                } else {
                    Toaster.e(R.string.listen_together_kicked)
                }
                cleanup()
            }

            is ListenTogetherEvent.Disconnected -> {
                Timber.tag(TAG).d("Disconnected from server")
                // Don't cleanup on disconnect - we might reconnect
                // cleanup() is called when leaving room intentionally or when kicked
            }

            is ListenTogetherEvent.Reconnecting -> {
                Timber.tag(TAG).d("Reconnecting: attempt ${event.attempt}/${event.maxAttempts}")
            }

            is ListenTogetherEvent.Reconnected -> {
                Timber.tag(TAG).d("Reconnected to room: ${event.roomCode}, isHost: ${event.isHost}")
                try {
                    hostPlayback.registerListener(
                        failureMessage = "Failed to re-add player listener after reconnect",
                        successMessage = "Re-added player listener after reconnect",
                    )
                    if (event.isHost) {
                        hostPlayback.publishReconnectedHost(event.state)
                    } else {
                        // Guest: ALWAYS sync to host's state after reconnection
                        Timber.tag(TAG).d("Reconnected as guest, syncing to host's current state")
                        applyReconnectSnapshot(event.state)
                    }
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Error handling Reconnected event")
                }
                // Recovery feedback for mid-session drops (silent reconnect is otherwise invisible
                // when the user is on the player screen)
                Toaster.i(R.string.listen_together_reconnected)
            }

            is ListenTogetherEvent.UserReconnected -> {
                Timber.tag(TAG).d("User reconnected: ${event.username}")
                // No action needed - reconnected user already synced via reconnect state
            }

            is ListenTogetherEvent.UserDisconnected -> {
                Timber.tag(TAG).d("User temporarily disconnected: ${event.username}")
                // User might reconnect, no action needed
            }

            is ListenTogetherEvent.HostChanged -> {
                Timber.tag(TAG).d("Host changed: new host is ${event.newHostName} (${event.newHostId})")
                val wasHost = isHost()
                val nowIsHost = event.newHostId == userId()

                hostPlayback.onHostChanged(wasHost, nowIsHost)
                // Make the role change visible even when the user is not on the room screen
                if (nowIsHost) {
                    Toaster.i(R.string.listen_together_you_are_host)
                } else {
                    Toaster.i(R.string.listen_together_new_host, event.newHostName)
                }
            }

            is ListenTogetherEvent.SuggestionApproved -> {
                Toaster.i(R.string.listen_together_suggestion_approved)
            }

            is ListenTogetherEvent.SuggestionRejected -> {
                val reason = event.reason.trim().takeUnless { it.isEmpty() || it == "Rejected by host" }
                if (reason != null) {
                    Toaster.i(R.string.listen_together_suggestion_rejected_reason, reason)
                } else {
                    Toaster.i(R.string.listen_together_suggestion_rejected)
                }
            }

            is ListenTogetherEvent.ConnectionError -> {
                Timber.tag(TAG).e("Connection error: ${event.error}")
                // The screen only toasts connection failures while a create/join is in
                // flight; a mid-session drop (user on the player screen) needs feedback too.
                val wasInRoom = isInRoom()
                cleanup()
                if (wasInRoom) Toaster.e(R.string.listen_together_connection_lost)
            }

            else -> Unit
        }
    }
}
