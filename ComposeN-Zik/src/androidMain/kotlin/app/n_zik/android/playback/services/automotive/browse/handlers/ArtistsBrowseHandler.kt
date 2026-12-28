package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.media3.common.MediaItem

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants

/** Browses artists while keeping device and remote media ids distinct. */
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
            PlayerServiceModern.ARTIST -> AutoCollectionFolders.ARTISTS.children(
                context,
                deviceCount = { onDevice.artists(context, database).size },
                count = { loadAutoHomeArtists(context, database, it).size },
            )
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
