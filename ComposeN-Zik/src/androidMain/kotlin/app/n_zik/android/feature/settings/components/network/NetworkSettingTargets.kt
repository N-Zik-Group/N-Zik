package app.n_zik.android.feature.settings.components.network

import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTarget
import app.n_zik.android.data.settings.followAndroidDataSaverKey
import app.n_zik.android.data.settings.isConnectionMeteredEnabledKey
import app.n_zik.android.data.settings.saveDataWhileRoamingKey

internal val connectionSettingsEntries = mapOf(
    isConnectionMeteredEnabledKey to SettingsEntryTarget(
        "network.connection_settings.enable_connection_metered", 6, R.string.network_settings,
        R.string.settings_network_data_saver_label,
        listOf(R.string.settings_network_data_saver_description, R.string.settings_data_saving_status),
    ),
    followAndroidDataSaverKey to SettingsEntryTarget(
        "network.connection_settings.follow_data_saver", 6, R.string.network_settings,
        R.string.settings_follow_data_saver, listOf(R.string.settings_follow_data_saver_description),
    ),
    saveDataWhileRoamingKey to SettingsEntryTarget(
        "network.connection_settings.save_while_roaming", 6, R.string.network_settings,
        R.string.settings_save_while_roaming, listOf(R.string.settings_save_while_roaming_description),
    ),
)

internal const val MOBILE_DOWNLOADS_TARGET = "network.download.allow_mobile_downloads"

internal val networkPolicyEntries = (connectionSettingsEntries.values + SettingsEntryTarget(
    MOBILE_DOWNLOADS_TARGET, 6, R.string.downloads_title, R.string.settings_allow_mobile_downloads,
    listOf(R.string.settings_downloads_wifi_only, R.string.settings_downloads_mobile_allowed),
)).toTypedArray()
