// Metrolist Project (C) 2026, licensed under GPL-3.0. See git history for contributors.

package app.n_zik.android.listentogether.room

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import com.google.protobuf.MessageLite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import app.n_zik.android.R
import app.n_zik.android.core.settings.DataStoreUtils
import app.n_zik.android.listentogether.ApproveJoinPayload
import app.n_zik.android.listentogether.ApproveSuggestionPayload
import app.n_zik.android.listentogether.JoinRequestPayload
import app.n_zik.android.listentogether.KickUserPayload
import app.n_zik.android.listentogether.LISTEN_TOGETHER_JOIN_BLOCKED_REASON
import app.n_zik.android.listentogether.ListenTogetherClient
import app.n_zik.android.listentogether.ListenTogetherEvent
import app.n_zik.android.listentogether.LogLevel
import app.n_zik.android.listentogether.MessageTypes
import app.n_zik.android.listentogether.RejectJoinPayload
import app.n_zik.android.listentogether.RejectSuggestionPayload
import app.n_zik.android.listentogether.SuggestionApprovedPayload
import app.n_zik.android.listentogether.SuggestionReceivedPayload
import app.n_zik.android.listentogether.SuggestionRejectedPayload
import app.n_zik.android.listentogether.TransferHostPayload
import app.n_zik.android.listentogether.reasonOrNull
import app.n_zik.android.listentogether.transport.ListenTogetherLog

internal class ListenTogetherHostModeration(
    private val context: Context,
    private val isHost: () -> Boolean,
    private val isGuest: () -> Boolean,
    private val send: (String, MessageLite) -> Boolean,
    private val pendingJoinRequests: MutableStateFlow<List<JoinRequestPayload>>,
    private val pendingSuggestions: MutableStateFlow<List<SuggestionReceivedPayload>>,
    private val roomNotifications: ListenTogetherNotifications,
    private val eventLog: ListenTogetherLog,
    private val isBlocked: (String) -> Boolean,
    private val emitEvent: (ListenTogetherEvent) -> Unit,
) {
    fun onJoinRequest(payload: JoinRequestPayload) {
        if (isBlocked(payload.username)) {
            eventLog.log(
                LogLevel.INFO,
                R.string.listen_together_log_event_join_request_from_blocked_user_ignored,
                eventLog.logDetail(R.string.listen_together_log_detail_user, payload.username),
            )
            rejectJoin(payload.userId, LISTEN_TOGETHER_JOIN_BLOCKED_REASON)
            return
        }

        pendingJoinRequests.update { it + payload }
        eventLog.log(
            LogLevel.INFO,
            R.string.listen_together_log_event_join_request_received,
            eventLog.logDetail(R.string.listen_together_log_detail_user, payload.username),
        )
        val autoApproval = DataStoreUtils.getBoolean(context, ListenTogetherClient.PREF_AUTO_APPROVAL, false)
        if (isHost()) {
            if (autoApproval) {
                eventLog.log(
                    LogLevel.INFO,
                    R.string.listen_together_log_event_auto_approving_join_request,
                    eventLog.logDetail(R.string.listen_together_log_detail_user, payload.username),
                )
                approveJoin(payload.userId)
            } else if (canPostNotifications()) {
                roomNotifications.showJoinRequest(payload)
            }
        }
        emitEvent(ListenTogetherEvent.JoinRequestReceived(payload.userId, payload.username))
    }

    fun onSuggestionReceived(payload: SuggestionReceivedPayload) {
        if (!isHost()) return
        if (isBlocked(payload.fromUsername)) {
            eventLog.log(
                LogLevel.INFO,
                R.string.listen_together_log_event_suggestion_from_blocked_user_ignored,
                eventLog.logDetail(R.string.listen_together_log_detail_user, payload.fromUsername),
            )
            return
        }

        val suggestionDetail = eventLog.logDetail(
            R.string.listen_together_log_detail_suggestion_from, payload.fromUsername, payload.trackInfo.title,
        )
        eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_suggestion_received, suggestionDetail)
        val autoApproval = DataStoreUtils.getBoolean(context, ListenTogetherClient.PREF_AUTO_APPROVE_SUGGESTIONS, false)
        if (autoApproval) {
            eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_auto_approving_suggestion, suggestionDetail)
            approveSuggestion(payload.suggestionId)
        } else {
            pendingSuggestions.update { it + payload }
            if (canPostNotifications()) roomNotifications.showSuggestion(payload)
        }
    }

    fun onSuggestionApproved(payload: SuggestionApprovedPayload) {
        eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_suggestion_approved, payload.trackInfo.title)

        roomNotifications.cancelSuggestion(payload.suggestionId)

        if (isGuest()) {
            emitEvent(ListenTogetherEvent.SuggestionApproved)
        }
    }

    fun onSuggestionRejected(payload: SuggestionRejectedPayload) {
        eventLog.log(LogLevel.WARNING, R.string.listen_together_log_event_suggestion_rejected, eventLog.logReason(payload.reasonOrNull))

        roomNotifications.cancelSuggestion(payload.suggestionId)

        if (isGuest()) {
            emitEvent(ListenTogetherEvent.SuggestionRejected(payload.reasonOrNull.orEmpty()))
        }
    }

    private fun canPostNotifications(): Boolean =
        ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun onNotHost(message: Int) {
        eventLog.log(LogLevel.ERROR, message, eventLog.logDetail(R.string.listen_together_log_detail_not_host))
    }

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
