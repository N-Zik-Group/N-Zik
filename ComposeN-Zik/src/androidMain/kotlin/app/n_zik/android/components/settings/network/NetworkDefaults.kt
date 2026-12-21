package app.n_zik.android.components.settings.network

import android.content.Context
import androidx.core.content.edit
import app.n_zik.android.bridge.AutoStopSettings
import app.n_zik.android.bridge.BridgeServerController
import app.n_zik.android.components.dialog.settings.stream.PreferredStreamClientDialog
import app.n_zik.android.components.dialog.settings.stream.StreamClientsSettingsDialog
import app.n_zik.android.components.settings.other.applyProxyDefaults
import app.n_zik.android.core.network.fullOfflineModeKey
import app.n_zik.android.core.settings.DEFAULT_VIDEO_QUALITY
import app.n_zik.android.core.settings.allowMobileDownloadsKey
import app.n_zik.android.core.settings.audioQualityFormatKey
import app.n_zik.android.core.settings.autoDownloadSongKey
import app.n_zik.android.core.settings.autoDownloadSongWhenAlbumBookmarkedKey
import app.n_zik.android.core.settings.autoDownloadSongWhenLikedKey
import app.n_zik.android.core.settings.autoDownloadSongWhenPlaylistBookmarkedKey
import app.n_zik.android.core.settings.followAndroidDataSaverKey
import app.n_zik.android.core.settings.imageQualityFormatKey
import app.n_zik.android.core.settings.isConnectionMeteredEnabledKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.putEnum
import app.n_zik.android.core.settings.saveDataWhileRoamingKey
import app.n_zik.android.core.settings.streamClientAndroidVrEnabledKey
import app.n_zik.android.core.settings.streamClientRestartNeededKey
import app.n_zik.android.core.settings.streamClientWebRemixEnabledKey
import app.n_zik.android.core.settings.videoQualityKey
import app.n_zik.android.enums.media.AudioQualityFormat
import app.n_zik.android.enums.media.DownloadQualityFormat
import app.n_zik.android.enums.media.ImageQualityFormat
import app.n_zik.android.enums.media.downloadQualityFormatKey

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
