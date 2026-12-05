// Metrolist Project (C) 2026, licensed under GPL-3.0. See git history for contributors.

package app.n_zik.android.listentogether

import com.google.protobuf.MessageLite
import kotlinx.coroutines.flow.MutableStateFlow

import app.n_zik.android.R

internal class ListenTogetherHostModeration(
    private val isHost: () -> Boolean,
    private val send: (String, MessageLite) -> Boolean,
    private val pendingJoinRequests: MutableStateFlow<List<JoinRequestPayload>>,
    private val pendingSuggestions: MutableStateFlow<List<SuggestionReceivedPayload>>,
    private val roomNotifications: ListenTogetherNotifications,
    private val onNotHost: (Int) -> Unit,
) {
    fun approveJoin(userId: String): Boolean {
        if (!isHost()) {
            onNotHost(R.string.listen_together_log_event_cannot_approve_join)
            return false
        }
        if (!send(MessageTypes.APPROVE_JOIN, ApproveJoinPayload(userId))) return false

        roomNotifications.cancelJoinRequest(userId)
        return true
    }

    fun rejectJoin(
        userId: String,
        reason: String? = null,
    ): Boolean {
        if (!isHost()) {
            onNotHost(R.string.listen_together_log_event_cannot_reject_join)
            return false
        }
        if (!send(MessageTypes.REJECT_JOIN, RejectJoinPayload(userId, reason))) return false
        pendingJoinRequests.value = pendingJoinRequests.value.filter { it.userId != userId }

        roomNotifications.cancelJoinRequest(userId)
        return true
    }

    fun kickUser(
        userId: String,
        reason: String? = null,
    ): Boolean {
        if (!isHost()) {
            onNotHost(R.string.listen_together_log_event_cannot_kick_user)
            return false
        }
        return send(MessageTypes.KICK_USER, KickUserPayload(userId, reason))
    }

    fun transferHost(newHostId: String): Boolean {
        if (!isHost()) {
            onNotHost(R.string.listen_together_log_event_cannot_transfer_host)
            return false
        }
        return send(MessageTypes.TRANSFER_HOST, TransferHostPayload(newHostId))
    }

    fun approveSuggestion(suggestionId: String): Boolean {
        if (!isHost()) {
            onNotHost(R.string.listen_together_log_event_cannot_approve_suggestion)
            return false
        }
        if (!send(MessageTypes.APPROVE_SUGGESTION, ApproveSuggestionPayload(suggestionId))) return false
        pendingSuggestions.value = pendingSuggestions.value.filter { it.suggestionId != suggestionId }

        roomNotifications.cancelSuggestion(suggestionId)
        return true
    }

    fun rejectSuggestion(
        suggestionId: String,
        reason: String? = null,
    ): Boolean {
        if (!isHost()) {
            onNotHost(R.string.listen_together_log_event_cannot_reject_suggestion)
            return false
        }
        if (!send(MessageTypes.REJECT_SUGGESTION, RejectSuggestionPayload(suggestionId, reason))) return false
        pendingSuggestions.value = pendingSuggestions.value.filter { it.suggestionId != suggestionId }

        roomNotifications.cancelSuggestion(suggestionId)
        return true
    }
}
