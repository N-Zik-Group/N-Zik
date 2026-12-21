package app.n_zik.android.feature.settings.components.network

import android.content.Context
import androidx.core.content.edit
import app.n_zik.android.integration.bridge.server.AutoStopSettings
import app.n_zik.android.integration.bridge.server.BridgeServerController
import app.n_zik.android.feature.settings.dialog.stream.PreferredStreamClientDialog
import app.n_zik.android.feature.settings.dialog.stream.StreamClientsSettingsDialog
import app.n_zik.android.feature.settings.components.other.applyProxyDefaults
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.data.settings.DEFAULT_VIDEO_QUALITY
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.data.settings.audioQualityFormatKey
import app.n_zik.android.data.settings.autoDownloadSongKey
import app.n_zik.android.data.settings.autoDownloadSongWhenAlbumBookmarkedKey
import app.n_zik.android.data.settings.autoDownloadSongWhenLikedKey
import app.n_zik.android.data.settings.autoDownloadSongWhenPlaylistBookmarkedKey
import app.n_zik.android.data.settings.followAndroidDataSaverKey
import app.n_zik.android.data.settings.imageQualityFormatKey
import app.n_zik.android.data.settings.isConnectionMeteredEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.settings.saveDataWhileRoamingKey
import app.n_zik.android.data.settings.streamClientAndroidVrEnabledKey
import app.n_zik.android.data.settings.streamClientRestartNeededKey
import app.n_zik.android.data.settings.streamClientWebRemixEnabledKey
import app.n_zik.android.data.settings.videoQualityKey
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.media.options.ImageQualityFormat
import app.n_zik.android.core.media.options.downloadQualityFormatKey

internal fun applyNetworkDefaults(context: Context) {
    BridgeServerController.setAutoStopNoClient(context, AutoStopSettings.DEFAULT_NO_CLIENT_MINUTES)
    BridgeServerController.setAutoStopInactivity(context, AutoStopSettings.DEFAULT_INACTIVITY_MINUTES)
    PreferredStreamClientDialog.reset(context)
    StreamClientsSettingsDialog.reset(context)
    applyProxyDefaults(context)
    context.preferences.edit {
        putBoolean(isConnectionMeteredEnabledKey, false)
        putBoolean(followAndroidDataSaverKey, true)
        putBoolean(saveDataWhileRoamingKey, true)
        putEnum(audioQualityFormatKey, AudioQualityFormat.Auto)
        putInt(videoQualityKey, DEFAULT_VIDEO_QUALITY)
        putEnum(imageQualityFormatKey, ImageQualityFormat.Auto)
        putBoolean(fullOfflineModeKey, false)
        putBoolean(streamClientWebRemixEnabledKey, true)
        putBoolean(streamClientAndroidVrEnabledKey, true)
        putBoolean(streamClientRestartNeededKey, false)
    }
}

internal fun applyDownloadDefaults(context: Context) {
    context.preferences.edit {
        putBoolean(allowMobileDownloadsKey, false)
        putBoolean(autoDownloadSongKey, false)
        putBoolean(autoDownloadSongWhenLikedKey, false)
        putBoolean(autoDownloadSongWhenAlbumBookmarkedKey, false)
        putBoolean(autoDownloadSongWhenPlaylistBookmarkedKey, false)
        putEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)
    }
}
