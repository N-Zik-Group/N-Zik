// Metrolist Project (C) 2026, licensed under GPL-3.0. See git history for contributors.

package app.n_zik.android.listentogether.transport

import android.content.Context
import app.n_zik.android.R
import app.n_zik.android.core.settings.DataStoreUtils
import app.n_zik.android.listentogether.ListenTogetherClient
import app.n_zik.android.listentogether.ListenTogetherServers
import app.n_zik.android.listentogether.LogLevel

internal fun migrateListenTogetherServerUrl(context: Context, eventLog: ListenTogetherLog, defaultServerUrl: String) {
    try {
        val configuredUrl = DataStoreUtils.getString(context, ListenTogetherClient.PREF_SERVER_URL, defaultServerUrl)
        val normalizedUrl = ListenTogetherServers.normalizeUrl(configuredUrl)

        if (normalizedUrl != configuredUrl && ListenTogetherServers.connectionUrl(normalizedUrl) != null) {
            eventLog.log(LogLevel.INFO, R.string.listen_together_log_event_migrating_server_url, eventLog.logDetail(R.string.listen_together_log_detail_url_migration, configuredUrl, normalizedUrl))
            if (DataStoreUtils.getString(context, ListenTogetherClient.PREF_SERVER_URL, defaultServerUrl) == configuredUrl) {
                DataStoreUtils.saveString(context, ListenTogetherClient.PREF_SERVER_URL, normalizedUrl)
            }
        }
    } catch (e: Exception) {
        eventLog.log(LogLevel.ERROR, R.string.listen_together_log_event_failed_to_migrate_server_url, e.message)
    }
}
