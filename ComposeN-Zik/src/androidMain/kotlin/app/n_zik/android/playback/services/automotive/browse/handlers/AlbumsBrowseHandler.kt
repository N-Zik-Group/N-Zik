package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.media3.common.MediaItem

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants

/** Browses albums while keeping device and remote media ids distinct. */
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
            PlayerServiceModern.ALBUM -> AutoCollectionFolders.ALBUMS.children(
                context,
                deviceCount = { onDevice.albums(context, database).size },
                count = { loadAutoHomeAlbums(context, database, it).size },
            )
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
