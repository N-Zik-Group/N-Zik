package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.first
import app.n_zik.android.feature.home.screen.loadHomeParentSongs
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showOnDeviceAlbumsKey
import app.n_zik.android.data.settings.showOnDeviceArtistsKey
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.collections.DislikedExclusion
import app.n_zik.android.playback.services.automotive.models.access.AutoParentalControl
import app.n_zik.android.playback.services.automotive.models.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants.ID_ALBUMS_ONDEVICE
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants.ID_ARTISTS_ONDEVICE
import app.n_zik.android.playback.controls.isExcludedByDuration
import app.n_zik.android.core.media.asMediaItem

/** Dedicated IDs keep device-only detail and playback separate from existing detail routes. */
internal class AutoDeviceGroupsBrowseHandler(
    private val scan: suspend (Context) -> DeviceLibrarySnapshot = { it.scanDeviceLibrary() },
) : BrowseHandler {

    override fun handles(parentId: String): Boolean =
        parentId == ID_ALBUMS_ONDEVICE || parentId == ID_ARTISTS_ONDEVICE || detailParent(parentId) != null

    fun detailParent(mediaId: String): String? {
        val category = mediaId.substringBefore('/')
        val groupId = mediaId.substringAfter('/', "")
        return category.takeIf {
            (it == ID_ALBUMS_ONDEVICE || it == ID_ARTISTS_ONDEVICE) && groupId.isNotEmpty() && '/' !in groupId
        }
    }

    private fun visible(context: Context, category: String): Boolean =
        context.isDeviceLibraryEnabled() && context.preferences.getBoolean(
            if (category == ID_ALBUMS_ONDEVICE) showOnDeviceAlbumsKey else showOnDeviceArtistsKey, true,
        )

    suspend fun albums(context: Context, database: Database, snapshot: DeviceLibrarySnapshot? = null): List<Album> {
        if (!visible(context, ID_ALBUMS_ONDEVICE)) return emptyList()
        val ids = (snapshot ?: scan(context)).albumIds
        if (ids.isEmpty()) return emptyList()
        val sort = context.preferences.getEnum(Preference.HOME_ON_DEVICE_ALBUMS_SORT_BY.key, AlbumSortBy.Title)
        val order = context.preferences.getEnum(Preference.HOME_ON_DEVICE_ALBUMS_SORT_ORDER.key, SortOrder.Ascending)
        return database.albumTable.sortInLibrary(sort, order, includeDeviceGroups = true).first()
            .filter { it.id in ids }
    }

    suspend fun artists(context: Context, database: Database, snapshot: DeviceLibrarySnapshot? = null): List<Artist> {
        if (!visible(context, ID_ARTISTS_ONDEVICE)) return emptyList()
        val ids = (snapshot ?: scan(context)).artistIds
        if (ids.isEmpty()) return emptyList()
        val sort = context.preferences.getEnum(Preference.HOME_ON_DEVICE_ARTISTS_SORT_BY.key, ArtistSortBy.Name)
        val order = context.preferences.getEnum(Preference.HOME_ON_DEVICE_ARTISTS_SORT_ORDER.key, SortOrder.Ascending)
        return database.artistTable.sortInLibrary(sort, order, includeDeviceGroups = true).first()
            .filter { it.id in ids }
    }

    suspend fun songs(parentId: String, context: Context, database: Database): List<Song> {
        val parentalControl = AutoParentalControl(context)
        if (parentId == ID_ALBUMS_ONDEVICE || parentId == ID_ARTISTS_ONDEVICE) {
            if (!visible(context, parentId)) return emptyList()
            val snapshot = scan(context)
            val songs = if (parentId == ID_ALBUMS_ONDEVICE) {
                loadHomeParentSongs(albums(context, database, snapshot).map(Album::id), database.songAlbumMapTable::songsForHomeAlbums) { id, song ->
                    song.id in snapshot.albumSongIds[id].orEmpty()
                }
            } else {
                loadHomeParentSongs(artists(context, database, snapshot).map(Artist::id), database.songArtistMapTable::songsForHomeArtists) { id, song ->
                    song.id in snapshot.artistSongIds[id].orEmpty()
                }
            }
            return songs.filter { parentalControl.allowsTitle(it.title) }
        }
        val category = detailParent(parentId) ?: return emptyList()
        if (!context.isDeviceLibraryEnabled()) return emptyList()
        val groupId = parentId.substringAfter('/')
        val snapshot = scan(context)
        val album = category == ID_ALBUMS_ONDEVICE
        val membership = if (album) snapshot.albumSongIds else snapshot.artistSongIds
        val currentSongIds = membership[groupId] ?: return emptyList()
        val songs = if (album) database.songAlbumMapTable.allSongsOf(groupId).first()
            else database.songArtistMapTable.allSongsBy(groupId).first()
        return songs.filter { it.id in currentSongIds && parentalControl.allowsTitle(it.title) }
    }

    suspend fun playableSongs(parentId: String, context: Context, database: Database): List<Song> {
        val candidates = songs(parentId, context, database)
        if (candidates.isEmpty()) return candidates
        val excluded = DislikedExclusion.excludedSongIds(context, database)
        val limit = context.preferences.getEnum(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled)
        return candidates.filter { it.id !in excluded && (limit == DurationInMinutes.Disabled || !it.asMediaItem.isExcludedByDuration(limit)) }
    }

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?,
    ): List<MediaItem> {
        val entries = when (parentId) {
            ID_ALBUMS_ONDEVICE -> albums(context, database).map { album ->
                CancellableAutoMediaItemMapper.mapAlbumToMediaItem(
                    parentId, album.id, album.title.orEmpty(), album.authorsText, album.thumbnailUrl,
                )
            }
            ID_ARTISTS_ONDEVICE -> artists(context, database).map { artist ->
                CancellableAutoMediaItemMapper.mapArtistToMediaItem(
                    parentId, artist.id, artist.name.orEmpty(), artist.thumbnailUrl,
                )
            }
            else -> songs(parentId, context, database).map { song ->
                CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = true)
            }
        }
        if (entries.isEmpty()) return emptyList()
        val isCategory = parentId == ID_ALBUMS_ONDEVICE || parentId == ID_ARTISTS_ONDEVICE
        if (isCategory && playableSongs(parentId, context, database).isEmpty()) return entries
        val action = AutoMediaIdContract.playlistShuffle(AutoMediaIdContract.deviceGroupAction(parentId))
        return listOf(AutoSessionConstants.shuffleItem(context, action)) + entries
    }
}
