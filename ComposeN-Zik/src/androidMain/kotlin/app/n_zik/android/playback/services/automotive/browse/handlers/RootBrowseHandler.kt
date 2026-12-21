package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.n_zik.android.feature.settings.dialog.home.HomeTabsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.buildHomeTabDefs
import app.n_zik.android.feature.home.screen.activeHomeTabIds
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.homeTabsOrderKey
import app.n_zik.android.data.settings.preferences

internal fun autoHomeTabIds(context: Context): List<String> {
    val prefs = context.preferences
    return activeHomeTabIds(
        HomeTabsSettingsDialog.parseOrder(prefs.getString(homeTabsOrderKey, "").orEmpty()).distinct(),
        quickPicks = prefs.getBoolean(enableQuickPicksPageKey, true),
        songs = prefs.getBoolean("hometab_songs_enabled", true),
        artists = prefs.getBoolean("hometab_artists_enabled", true),
        albums = prefs.getBoolean("hometab_albums_enabled", true),
        playlists = prefs.getBoolean("hometab_playlists_enabled", true),
        offlineMode = OfflineMode.enabled(context),
    )
}

class RootBrowseHandler : BrowseHandler {
    override fun handles(parentId: String): Boolean = parentId == PlayerServiceModern.ROOT

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?
    ): List<MediaItem> {
        val categories = buildHomeTabDefs()
        val active = autoHomeTabIds(context)
        return active.map { tab ->
            val (id, type) = when (tab) {
                "quickpicks" -> AutoSessionConstants.ID_QUICK_PICKS to MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                "artists" -> PlayerServiceModern.ARTIST to MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS
                "albums" -> PlayerServiceModern.ALBUM to MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
                "playlists" -> PlayerServiceModern.PLAYLIST to MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
                else -> PlayerServiceModern.SONG to MediaMetadata.MEDIA_TYPE_PLAYLIST
            }
            val category = categories.getValue(tab)
            browsableMediaItem(id, context.getString(category.labelRes), null, drawableUri(context, category.iconRes), type)
        }
    }
}
