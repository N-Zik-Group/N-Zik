package app.n_zik.android.playback.services.automotive.browse.playlist

import android.content.Context
import kotlinx.coroutines.flow.first
import app.n_zik.android.feature.home.screen.library.matchesOnDevicePlaylist
import app.n_zik.android.feature.home.screen.songs.eligibleTopSongs
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.isYouTubePlaylistSource
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.ondevice.groupByDeviceAvailability
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.data.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.data.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.feature.library.options.MaxTopPlaylistItems
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.access.autoDownloads
import app.n_zik.android.playback.services.automotive.session.selection.retainScannedAutoSongs
import app.n_zik.android.playback.services.isUnmatchedImport
import app.n_zik.android.feature.library.playlists.local.screen.tracks.defaultPlaylistSongSort

/** Importers tag unresolved provider rows before they have any listening history. */
internal fun Song.isUnmatchedPlaylistImport(): Boolean = isUnmatchedImport

/** Orders legacy Favorites without changing which entries the legacy route exposes. */
internal suspend fun loadAutoFavorites(context: Context, database: Database, downloads: MyDownloadHelper): List<Song> {
    val preferences = context.preferences
    val sort = Preference.HOME_SONGS_FAVORITES_SORT_BY.let { preferences.getEnum(it.key, it.default) }
    val order = Preference.HOME_SONGS_FAVORITES_SORT_ORDER.let { preferences.getEnum(it.key, it.default) }
    val songs = when (sort) {
        SongSortBy.OnDevice -> loadAutoDeviceSortedFavorites(context, database, order)
        SongSortBy.Downloaded -> {
            downloads.getDownloadManager(context)
            val downloadedIds = downloads.autoDownloads().keys
            val songs = database.songTable.sortFavorites(SongSortBy.Title, SortOrder.Ascending).first()
            if (order == SortOrder.Ascending) songs.sortedByDescending { it.id in downloadedIds }
            else songs.sortedBy { it.id in downloadedIds }
        }
        else -> database.songTable.sortFavorites(sort, order).first()
    }
    return songs.filterNot(Song::isUnmatchedPlaylistImport)
}

private suspend fun loadAutoDeviceSortedFavorites(context: Context, database: Database, order: SortOrder): List<Song> {
    val enabled = context.isDeviceLibraryEnabled()
    val songs = database.songTable.sortFavorites(SongSortBy.Title, if (enabled) SortOrder.Ascending else order).first()
    if (!enabled) return songs
    val availableIds = context.scanDeviceLibrary().songIds
    return songs.groupByDeviceAvailability(order) { it.id in availableIds }
}

/** Loads the phone's playlist order for both browse snapshots and playback actions. */
internal suspend fun loadAutoPlaylistSongs(
    context: Context,
    database: Database,
    downloadHelper: MyDownloadHelper,
    playlistId: Long,
    onDeviceOnly: Boolean = false,
    availableSongIds: Set<String>? = null,
): List<Song> {
    val playlist = database.playlistTable.findById(playlistId).first() ?: return emptyList()
    val isRewind = RewindPlaylists.isReservedName(playlist.name)
    if (isRewind && !RewindPlaylists.visibility(context).visibleInLibrary(playlist.name)) return emptyList()
    if (onDeviceOnly && (!context.isDeviceLibraryEnabled() || !playlist.matchesOnDevicePlaylist(null))) return emptyList()
    val parentalControl = context.preferences.getBoolean(parentalControlEnabledKey, false)
    val songs = sortAutoPlaylistSongs(context, database, downloadHelper, playlist, isRewind, onDeviceOnly)
        .filterNot { it.isUnmatchedPlaylistImport() || (parentalControl && it.title.hasExplicitPrefix()) }
    if (!onDeviceOnly) return songs
    val availableIds = availableSongIds ?: context.scanDeviceLibrary().songIds
    return songs.filter { it.id in availableIds }
}

private suspend fun sortAutoPlaylistSongs(
    context: Context,
    database: Database,
    downloadHelper: MyDownloadHelper,
    playlist: Playlist,
    isRewind: Boolean,
    onDeviceOnly: Boolean,
): List<Song> {
    val playlistId = playlist.id
    val preferences = context.preferences
    val savedSort = preferences.getString("PlaylistSongsSortBy_$playlistId", null)
    val knownDefault = defaultPlaylistSongSort(playlist.browseId, isRewind)
    val sortBy = PlaylistSongSortBy.entries.firstOrNull { it.name == savedSort } ?: knownDefault
    val sortOrder = preferences.getEnum("PlaylistSongsSortOrder_$playlistId", SortOrder.Ascending)
    if (sortBy == PlaylistSongSortBy.OnDevice) {
        val groupByDevice = !onDeviceOnly && context.isDeviceLibraryEnabled() &&
            !isYouTubePlaylistSource(playlist.browseId, playlist.isYoutubePlaylist)
        val songs = database.songPlaylistMapTable.sortSongs(
            playlistId, PlaylistSongSortBy.Title, if (groupByDevice) SortOrder.Ascending else sortOrder,
        ).first()
        if (!groupByDevice) return songs
        val availableIds = context.scanDeviceLibrary().songIds
        return songs.groupByDeviceAvailability(sortOrder) { it.id in availableIds }
    }
    if (sortBy != PlaylistSongSortBy.Downloaded) {
        val songs = database.songPlaylistMapTable.sortSongs(playlistId, sortBy, sortOrder).first()
        if (savedSort != null || sortBy != PlaylistSongSortBy.Title) return songs
        val inferredSort = defaultPlaylistSongSort(playlist.browseId, isRewind, songs)
        return if (inferredSort == sortBy) songs
            else database.songPlaylistMapTable.sortSongs(playlistId, inferredSort, sortOrder).first()
    }

    // Downloaded reverses group priority only; titles stay ascending within both groups.
    val downloadedIds = downloadHelper.autoDownloads().values
        .mapTo(hashSetOf()) { it.request.id }
    val songs = database.songPlaylistMapTable
        .sortSongs(playlistId, PlaylistSongSortBy.Title, SortOrder.Ascending).first()
    return if (sortOrder == SortOrder.Ascending) songs.sortedByDescending { it.id in downloadedIds }
        else songs.sortedBy { it.id in downloadedIds }
}

/** The legacy Top playlist is all-time. Its detail view applies the configured sort after ranking. */
internal suspend fun loadAutoTopPlaylist(
    context: Context,
    database: Database,
    access: AutoAccessPolicy,
    visibleIds: Set<String>? = null,
): List<Song> {
    val prefs = context.preferences
    val limit = prefs.getEnum(MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10`)
        .toInt(prefs.getInt(MaxTopPlaylistItemsCustomValueKey, 10))
    val candidates = database.eventTable.findSongsMostPlayedBetween(from = 0L).first()
        .filter { visibleIds == null || it.id in visibleIds }
    return access.availableSongs(retainScannedAutoSongs(context, candidates)).eligibleTopSongs(
        limit,
        prefs.getEnum(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled),
        prefs.getBoolean(parentalControlEnabledKey, false),
    )
}
