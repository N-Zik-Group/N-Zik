// Metrolist Project (C) 2026, licensed under GPL-3.0. See git history for contributors.
package app.n_zik.android.feature.listentogether.session.room

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.feature.listentogether.session.transport.LogLevel
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherLog

internal class ListenTogetherBlockedUsers(
    private val sessionPreferences: ListenTogetherSessionPreferences,
    private val scope: CoroutineScope,
    private val eventLog: ListenTogetherLog,
) {
    /** Block a user permanently (internal list). Prevents their join requests and suggestions from appearing. */
    fun blockUser(username: String, removeBlockedRequests: () -> Unit) {
        sessionPreferences.blockUser(username)

        removeBlockedRequests()
        scope.launch {
            saveBlockedUsernames()
        }

        eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_user_blocked, username)
    }

    /** Unblock a previously blocked user */
    fun unblockUser(username: String) {
        sessionPreferences.unblockUser(username)

        scope.launch {
            saveBlockedUsernames()
        }

        eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_user_unblocked, username)
    }

    /** Check if a user is blocked */
    fun isUserBlocked(username: String): Boolean = username in sessionPreferences.blockedUsernames.value

    private fun saveBlockedUsernames() {
        sessionPreferences.saveBlockedUsernames { error ->
            eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_failed_to_save_blocked_usernames, error.message)
        }
    }
}
