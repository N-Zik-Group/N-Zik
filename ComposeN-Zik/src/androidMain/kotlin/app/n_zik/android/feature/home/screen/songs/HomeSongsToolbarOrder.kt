package app.n_zik.android.feature.home.screen.songs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import org.json.JSONArray
import app.n_zik.android.feature.settings.dialog.home.HomeSongsToolbarSettingsDialog
import app.n_zik.android.feature.library.playlists.menu.actions.playlistActionsAnchor
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.data.settings.homeSongsDislikedToolbarOrderKey
import app.n_zik.android.data.settings.homeSongsDownloadedToolbarOrderKey
import app.n_zik.android.data.settings.homeSongsFavoritesToolbarOrderKey
import app.n_zik.android.data.settings.homeSongsHistoryToolbarOrderKey
import app.n_zik.android.data.settings.homeSongsOfflineToolbarOrderKey
import app.n_zik.android.data.settings.homeSongsOnDeviceToolbarOrderKey
import app.n_zik.android.data.settings.homeSongsToolbarOrderKey
import app.n_zik.android.data.settings.homeSongsTopToolbarOrderKey
import app.n_zik.android.data.settings.rememberPreference

internal data class HomeSongsToolbarOrder(
    val visible: List<String>,
    val playlistAnchor: String?,
)

@Composable
internal fun rememberHomeSongsToolbarOrder(builtInPlaylist: BuiltInPlaylist): HomeSongsToolbarOrder {
    val homeSongsToolbarOrderPrefAll by rememberPreference( homeSongsToolbarOrderKey, "" )
    val homeSongsToolbarOrderPrefFavorites by rememberPreference( homeSongsFavoritesToolbarOrderKey, "" )
    val homeSongsToolbarOrderPrefOffline by rememberPreference( homeSongsOfflineToolbarOrderKey, "" )
    val homeSongsToolbarOrderPrefDownloaded by rememberPreference( homeSongsDownloadedToolbarOrderKey, "" )
    val homeSongsToolbarOrderPrefHistory by rememberPreference( homeSongsHistoryToolbarOrderKey, "" )
    val homeSongsToolbarOrderPrefTop by rememberPreference( homeSongsTopToolbarOrderKey, "" )
    val homeSongsToolbarOrderPrefOnDevice by rememberPreference( homeSongsOnDeviceToolbarOrderKey, "" )
    val homeSongsToolbarOrderPrefDisliked by rememberPreference( homeSongsDislikedToolbarOrderKey, "" )

    val currentToolbarOrderPref = when(builtInPlaylist) {
        BuiltInPlaylist.All -> homeSongsToolbarOrderPrefAll
        BuiltInPlaylist.Favorites -> homeSongsToolbarOrderPrefFavorites
        BuiltInPlaylist.Offline -> homeSongsToolbarOrderPrefOffline
        BuiltInPlaylist.Downloaded -> homeSongsToolbarOrderPrefDownloaded
        BuiltInPlaylist.History -> homeSongsToolbarOrderPrefHistory
        BuiltInPlaylist.Top -> homeSongsToolbarOrderPrefTop
        BuiltInPlaylist.OnDevice -> homeSongsToolbarOrderPrefOnDevice
        BuiltInPlaylist.Disliked -> homeSongsToolbarOrderPrefDisliked
    }

    val defaultToolbarOrder = HomeSongsToolbarSettingsDialog.tabAvailableIds[builtInPlaylist] ?: HomeSongsToolbarSettingsDialog.allButtonIds
    val order = try {
        if (currentToolbarOrderPref.isBlank()) defaultToolbarOrder else {
            val arr = JSONArray(currentToolbarOrderPref)
            val savedIds = (0 until arr.length()).map { arr.getString(it) }.distinct()
            val available = defaultToolbarOrder.toSet()
            val filtered = savedIds.filter { it in available }
            val missing = defaultToolbarOrder.filter { it !in filtered }
            filtered + missing
        }
    } catch (_: Exception) { defaultToolbarOrder }

    val toolbarPrefix = HomeSongsToolbarSettingsDialog.getTabPrefix(builtInPlaylist)
    val visibleToolbarOrder = order.filter { id ->
        val toggleKey = "${toolbarPrefix}_ts_$id"
        key(toggleKey) {
            id in HomeSongsToolbarSettingsDialog.lockedIds || rememberPreference(toggleKey, true).value
        }
    }
    return HomeSongsToolbarOrder(visibleToolbarOrder, playlistActionsAnchor(visibleToolbarOrder))
}
