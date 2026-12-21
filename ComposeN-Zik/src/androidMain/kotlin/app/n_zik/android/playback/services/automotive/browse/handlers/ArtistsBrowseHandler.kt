package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.home.artistsDefaultOrder
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.models.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.settings.homeArtistsOrderKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showOnDeviceArtistsKey

class ArtistsBrowseHandler internal constructor(
    private val onDevice: AutoDeviceGroupsBrowseHandler = AutoDeviceGroupsBrowseHandler(),
) : BrowseHandler {
    override fun handles(parentId: String): Boolean = parentId == PlayerServiceModern.ARTIST ||
            parentId.startsWith("ARTISTS_") || parentId.startsWith("ID_ARTISTS_")

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?
    ): List<MediaItem> {
        return when (autoOriginParent(parentId)) {
            PlayerServiceModern.ARTIST -> {
                val showFavorites = autoHomeCollectionVisible(context, AutoSessionConstants.ID_ARTISTS_FAVORITES)
                val showDisliked = autoHomeCollectionVisible(context, AutoSessionConstants.ID_ARTISTS_DISLIKED)
                val onDeviceCount = if (context.isDeviceLibraryEnabled() && context.preferences.getBoolean(showOnDeviceArtistsKey, true)) {
                    onDevice.artists(context, database).size
                } else null
                val libraryCount = countAutoFolder(AutoSessionConstants.ID_ARTISTS_LIBRARY) {
                    loadAutoHomeArtists(context, database, AutoSessionConstants.ID_ARTISTS_LIBRARY).size
                }
                val favoritesCount = if (showFavorites) countAutoFolder(AutoSessionConstants.ID_ARTISTS_FAVORITES) {
                    loadAutoHomeArtists(context, database, AutoSessionConstants.ID_ARTISTS_FAVORITES).size
                } else null
                val dislikedCount = if (showDisliked) countAutoFolder(AutoSessionConstants.ID_ARTISTS_DISLIKED) {
                    loadAutoHomeArtists(context, database, AutoSessionConstants.ID_ARTISTS_DISLIKED).size
                } else null
                val categoryItems = mutableMapOf(
                    "all" to browsableMediaItem(AutoSessionConstants.ID_ARTISTS_LIBRARY, context.getString(R.string.common_option_all), libraryCount, drawableUri(context, R.drawable.artist), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
                    "favorites" to browsableMediaItem(AutoSessionConstants.ID_ARTISTS_FAVORITES, context.getString(R.string.library_favorites_title), favoritesCount, drawableUri(context, R.drawable.heart), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
                    "disliked" to browsableMediaItem(AutoSessionConstants.ID_ARTISTS_DISLIKED, context.getString(R.string.library_disliked_title), dislikedCount, drawableUri(context, R.drawable.heart_dislike), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS)
                )
                val historyId = AutoSessionConstants.ID_ARTISTS_HISTORY
                if (autoHomeCollectionVisible(context, historyId)) {
                    categoryItems["history"] = browsableMediaItem(
                        historyId, context.getString(R.string.library_history_title),
                        countAutoFolder(historyId) { loadAutoHomeArtists(context, database, historyId).size },
                        drawableUri(context, R.drawable.history), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS,
                    )
                }
                if (onDeviceCount != null) {
                    categoryItems["on_device"] = browsableMediaItem(
                        AutoSessionConstants.ID_ARTISTS_ONDEVICE, context.getString(R.string.library_on_device_title),
                        onDeviceCount.toString(), drawableUri(context, R.drawable.folder), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS,
                    )
                }
                homeCategoryOrder(context, homeArtistsOrderKey, artistsDefaultOrder)
                    .mapNotNull { id ->
                        when (id) {
                            "favorites" -> categoryItems[id].takeIf { showFavorites }
                            "disliked" -> categoryItems[id].takeIf { showDisliked }
                            else -> categoryItems[id]
                        }
                    }
            }
            AutoSessionConstants.ID_ARTISTS_LIBRARY,
            AutoSessionConstants.ID_ARTISTS_HISTORY,
            AutoSessionConstants.ID_ARTISTS_FAVORITES,
            AutoSessionConstants.ID_ARTISTS_DISLIKED -> {
                if (!autoHomeCollectionVisible(context, autoOriginParent(parentId))) return emptyList()
                val collections = loadAutoHomeArtists(context, database, parentId)
                if (autoOriginParent(parentId) == parentId && autoOriginAvailable(parentId)) {
                    return autoOriginFolders(context, parentId, collections) { it.isYoutubeArtist }
                }
                val entries = collections.map { artist ->
                    val category = if (isDeviceArtistId(artist.id)) AutoSessionConstants.ID_ARTISTS_ONDEVICE
                        else PlayerServiceModern.ARTIST
                    CancellableAutoMediaItemMapper.mapArtistToMediaItem(
                        category, artist.id, artist.name.orEmpty(), artist.thumbnailUrl,
                    )
                }
                listOf(AutoSessionConstants.shuffleItem(context, "${parentId}_SHUFFLE")) + entries
            }
            else -> emptyList()
        }
    }
}
