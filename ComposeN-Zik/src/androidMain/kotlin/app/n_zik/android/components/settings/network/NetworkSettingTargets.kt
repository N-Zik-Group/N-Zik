package app.n_zik.android.components.settings.network

import app.n_zik.android.R
import app.n_zik.android.components.settings.common.SettingsEntryTarget
import app.n_zik.android.utils.allowMobileDownloadsKey
import app.n_zik.android.utils.followAndroidDataSaverKey
import app.n_zik.android.utils.isConnectionMeteredEnabledKey
import app.n_zik.android.utils.saveDataWhileRoamingKey
import app.n_zik.android.utils.videoQualityKey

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

internal object NetworkSettingTargets {
    val cards = listOf(
        NetworkCardTargets("network.card.server", emptyList(), listOf("bridgeServer"), "pcserver"),
        NetworkCardTargets("network.card.status", emptyList(), listOf("image-status", "audio-status", "download-status")),
        NetworkCardTargets("network.card.quality", listOf("audioQualityFormat", videoQualityKey, "imageQualityFormat", "downloadQualityFormat"), listOf("update-downloads", "restart-player")),
        NetworkCardTargets(
            "network.card.connection",
            connectionSettingsEntries.keys.toList(),
        ),
        NetworkCardTargets("network.card.offline", listOf("fullOfflineModeEnabled"), focusId = "offline"),
        NetworkCardTargets("network.card.download", listOf(allowMobileDownloadsKey, "autoDownloadSong", "autoDownloadSongWhenLiked", "autoDownloadSongWhenAlbumBookmarked", "autoDownloadSongWhenPlaylistBookmarked")),
        NetworkCardTargets("network.card.reset", emptyList(), listOf("applyNetworkDefaults")),
    )
    val ids = cards.flatMap { card ->
        listOf(card.id) + card.preferenceKeys.map { "${card.id}.setting.$it" } +
            card.actions.map { "${card.id}.action.$it" }
    }
}

internal data class NetworkCardTargets(
    val id: String,
    val preferenceKeys: List<String>,
    val actions: List<String> = emptyList(),
    val focusId: String? = null,
)
