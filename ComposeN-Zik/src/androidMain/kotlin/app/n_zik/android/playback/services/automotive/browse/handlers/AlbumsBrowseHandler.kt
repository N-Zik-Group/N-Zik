package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.home.albumsDefaultOrder
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.models.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.settings.homeAlbumsOrderKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showOnDeviceAlbumsKey

class AlbumsBrowseHandler internal constructor(
    private val onDevice: AutoDeviceGroupsBrowseHandler = AutoDeviceGroupsBrowseHandler(),
) : BrowseHandler {
    override fun handles(parentId: String): Boolean = parentId == PlayerServiceModern.ALBUM ||
            parentId.startsWith("ALBUMS_") || parentId.startsWith("ID_ALBUMS_")

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?
    ): List<MediaItem> {
        return when (autoOriginParent(parentId)) {
            PlayerServiceModern.ALBUM -> {
                val showFavorites = autoHomeCollectionVisible(context, AutoSessionConstants.ID_ALBUMS_FAVORITES)
                val showDisliked = autoHomeCollectionVisible(context, AutoSessionConstants.ID_ALBUMS_DISLIKED)
                val onDeviceCount = if (context.isDeviceLibraryEnabled() && context.preferences.getBoolean(showOnDeviceAlbumsKey, true)) {
                    onDevice.albums(context, database).size
                } else null
                val libraryCount = countAutoFolder(AutoSessionConstants.ID_ALBUMS_LIBRARY) {
                    loadAutoHomeAlbums(context, database, AutoSessionConstants.ID_ALBUMS_LIBRARY).size
                }
                val favoritesCount = if (showFavorites) countAutoFolder(AutoSessionConstants.ID_ALBUMS_FAVORITES) {
                    loadAutoHomeAlbums(context, database, AutoSessionConstants.ID_ALBUMS_FAVORITES).size
                } else null
                val dislikedCount = if (showDisliked) countAutoFolder(AutoSessionConstants.ID_ALBUMS_DISLIKED) {
                    loadAutoHomeAlbums(context, database, AutoSessionConstants.ID_ALBUMS_DISLIKED).size
                } else null
                val categoryItems = mutableMapOf(
                    "all" to browsableMediaItem(AutoSessionConstants.ID_ALBUMS_LIBRARY, context.getString(R.string.common_option_all), libraryCount, drawableUri(context, R.drawable.album), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
                    "favorites" to browsableMediaItem(AutoSessionConstants.ID_ALBUMS_FAVORITES, context.getString(R.string.library_favorites_title), favoritesCount, drawableUri(context, R.drawable.heart), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
                    "disliked" to browsableMediaItem(AutoSessionConstants.ID_ALBUMS_DISLIKED, context.getString(R.string.library_disliked_title), dislikedCount, drawableUri(context, R.drawable.heart_dislike), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)
                )
                val historyId = AutoSessionConstants.ID_ALBUMS_HISTORY
                if (autoHomeCollectionVisible(context, historyId)) {
                    categoryItems["history"] = browsableMediaItem(
                        historyId, context.getString(R.string.library_history_title),
                        countAutoFolder(historyId) { loadAutoHomeAlbums(context, database, historyId).size },
                        drawableUri(context, R.drawable.history), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS,
                    )
                }
                if (onDeviceCount != null) {
                    categoryItems["on_device"] = browsableMediaItem(
                        AutoSessionConstants.ID_ALBUMS_ONDEVICE, context.getString(R.string.library_on_device_title),
                        onDeviceCount.toString(), drawableUri(context, R.drawable.folder), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS,
                    )
                }
                homeCategoryOrder(context, homeAlbumsOrderKey, albumsDefaultOrder)
                    .mapNotNull { id ->
                        when (id) {
                            "favorites" -> categoryItems[id].takeIf { showFavorites }
                            "disliked" -> categoryItems[id].takeIf { showDisliked }
                            else -> categoryItems[id]
                        }
                    }
            }
            AutoSessionConstants.ID_ALBUMS_LIBRARY,
            AutoSessionConstants.ID_ALBUMS_HISTORY,
            AutoSessionConstants.ID_ALBUMS_FAVORITES,
            AutoSessionConstants.ID_ALBUMS_DISLIKED -> {
                if (!autoHomeCollectionVisible(context, autoOriginParent(parentId))) return emptyList()
                val collections = loadAutoHomeAlbums(context, database, parentId)
                if (autoOriginParent(parentId) == parentId && autoOriginAvailable(parentId)) {
                    return autoOriginFolders(context, parentId, collections) { it.isYoutubeAlbum }
                }
                val entries = collections.map { album ->
                    val category = if (isDeviceAlbumId(album.id)) AutoSessionConstants.ID_ALBUMS_ONDEVICE
                        else PlayerServiceModern.ALBUM
                    CancellableAutoMediaItemMapper.mapAlbumToMediaItem(
                        category, album.id, album.title.orEmpty(), album.authorsText, album.thumbnailUrl,
                    )
                }
                listOf(AutoSessionConstants.shuffleItem(context, "${parentId}_SHUFFLE")) + entries
            }
            else -> emptyList()
        }
    }
}
