// Ported from Metrolist (GPL-3.0, https://github.com/MetrolistGroup/Metrolist):
// app/src/main/kotlin/com/metrolist/music/listentogether/ListenTogetherActionReceiver.kt
package app.n_zik.android.feature.listentogether.session

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.launch

import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient

class ListenTogetherActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val client = ListenTogetherClient.getInstance() ?: return
        val notifId = intent.getIntExtra(ListenTogetherClient.EXTRA_NOTIFICATION_ID, 0)

        // Cancel the notification immediately
        NotificationManagerCompat.from(context).cancel(notifId)

        when (intent.action) {
            ListenTogetherClient.ACTION_APPROVE_JOIN -> {
                val userId = intent.getStringExtra(ListenTogetherClient.EXTRA_USER_ID) ?: return
                scope.launch {
                    client.approveJoin(userId)
                }
            }
            ListenTogetherClient.ACTION_REJECT_JOIN -> {
                val userId = intent.getStringExtra(ListenTogetherClient.EXTRA_USER_ID) ?: return
                scope.launch {
                    client.rejectJoin(userId, null)
                }
            }
            ListenTogetherClient.ACTION_APPROVE_SUGGESTION -> {
                val suggestionId = intent.getStringExtra(ListenTogetherClient.EXTRA_SUGGESTION_ID) ?: return
                scope.launch {
                    client.approveSuggestion(suggestionId)
                }
            }
            ListenTogetherClient.ACTION_REJECT_SUGGESTION -> {
                val suggestionId = intent.getStringExtra(ListenTogetherClient.EXTRA_SUGGESTION_ID) ?: return
                scope.launch {
                    client.rejectSuggestion(suggestionId, null)
                }
            }
        }
    }

    companion object {
        private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)
    }
}
