package app.n_zik.android.feature.home.screen.songs

import android.content.Context
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.util.fastFilter
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.observeDeviceLibrary
import app.n_zik.android.data.recommendations.eligibleTopSongs
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.hasAvailableStreamingEntry
import app.n_zik.android.playback.services.isLocal

@UnstableApi
internal fun homeSongsFlow(
    context: Context,
    builtInPlaylist: BuiltInPlaylist,
    songSort: Sort<SongSortBy>,
    databaseOrder: SortOrder,
    excludeHidden: Boolean,
    includeDeviceSongs: Boolean,
    groupByDevice: Boolean,
    binder: PlayerServiceModern.Binder?,
    downloadedIds: Set<String>,
    completedDownloads: () -> Set<String>,
    topFrom: () -> Long,
    topLimit: Int,
    parentalControl: Boolean,
    excludeSongWithDurationLimit: DurationInMinutes,
    sourceFilter: FilterBy,
): Flow<List<Song>> {
    fun List<Song>.sortByDownload() = homeSongsByDownload(this, songSort.sortOrder, downloadedIds)

    fun List<Song>.respectDownloadOrder() =
        if (songSort.sortBy == SongSortBy.Downloaded) sortByDownload() else this

    val retrievedSongs = when (builtInPlaylist) {
        BuiltInPlaylist.All, BuiltInPlaylist.Disliked -> allHomeSongs(
            builtInPlaylist, songSort, databaseOrder, excludeHidden, includeDeviceSongs, downloadedIds,
        )

        BuiltInPlaylist.History -> historySongsFlow(songSort.sortBy, databaseOrder, downloadedIds)

        BuiltInPlaylist.Downloaded -> {
            Database.songTable.sortAll(songSort.sortBy, songSort.sortOrder)
                .filterCompletedDownloads(snapshotFlow { completedDownloads() })
        }

        BuiltInPlaylist.Offline -> cachedHomeSongs(binder, songSort, excludeHidden) { it.respectDownloadOrder() }

        BuiltInPlaylist.Favorites -> {
            if (songSort.sortBy == SongSortBy.Downloaded) {
                Database.songTable.sortFavorites( SongSortBy.Title, SortOrder.Ascending )
                    .map { it.sortByDownload() }
            } else {
                Database.songTable.sortFavorites( songSort.sortBy, databaseOrder )
            }
        }

        BuiltInPlaylist.Top -> Database.eventTable.findSongsMostPlayedBetween(
            from = topFrom(),
        )

        BuiltInPlaylist.OnDevice -> flowOf( emptyList() )

    }

    val selectedPlaylist = builtInPlaylist
    val librarySongs = retrievedSongs.withDeviceSongs(
        context, includeDeviceSongs, groupByDevice, selectedPlaylist, excludeHidden,
    )

    return librarySongs.map { songs ->
        val selected = songs.fromHomeSource(sourceFilter)
        when (selectedPlaylist) {
            BuiltInPlaylist.Disliked -> selected
            BuiltInPlaylist.Top -> {
                val ranked = selected.eligibleTopSongs(topLimit, excludeSongWithDurationLimit, parentalControl)
                ranked.respectDownloadOrder()
            }
            else -> selected.filter { it.likedAt != -1L }
        }
    }
}

private fun List<Song>.fromHomeSource(source: FilterBy): List<Song> = when (source) {
    FilterBy.All -> this
    FilterBy.YoutubeLibrary -> filter { it.isYoutubeSong }
    FilterBy.Local -> filterNot { it.isYoutubeSong }
}

private fun allHomeSongs(
    builtInPlaylist: BuiltInPlaylist,
    songSort: Sort<SongSortBy>,
    databaseOrder: SortOrder,
    excludeHidden: Boolean,
    includeDeviceSongs: Boolean,
    downloadedIds: Set<String>,
): Flow<List<Song>> {
    val dislikedOnly = builtInPlaylist == BuiltInPlaylist.Disliked
    val byDownload = songSort.sortBy == SongSortBy.Downloaded
    val rows = Database.songTable.sortAll(
        if (byDownload) SongSortBy.Title else songSort.sortBy,
        if (byDownload) SortOrder.Ascending else databaseOrder,
        excludeHidden = excludeHidden && !includeDeviceSongs,
        dislikedOnly = dislikedOnly,
    )
    return if (byDownload) rows.map { homeSongsByDownload(it, songSort.sortOrder, downloadedIds) } else rows
}

@UnstableApi
private fun cachedHomeSongs(
    binder: PlayerServiceModern.Binder?,
    songSort: Sort<SongSortBy>,
    excludeHidden: Boolean,
    order: (List<Song>) -> List<Song>,
): Flow<List<Song>> {
    if (binder == null) return flowOf(emptyList())
    return Database.songTable.cachedCandidates(
        songSort.sortBy,
        if (songSort.sortBy == SongSortBy.Downloaded) SortOrder.Ascending else songSort.sortOrder,
        excludeHidden = excludeHidden,
    ).combine(binder.streamingCacheTotals.dropWhile { it == null }) { list, snapshot ->
        if (snapshot == null) return@combine emptyList()
        val cache = binder.cache
        val keys = synchronized(cache) {
            if (binder.streamingCacheTotals.value == null) emptySet() else cache.keys
        }
        val cachedSongs = list.fastFilter { song ->
            song.id in keys && binder.streamingCacheTotals.value != null && cache.hasAvailableStreamingEntry(song.id)
        }
        order(cachedSongs)
    }
}

private fun Flow<List<Song>>.withDeviceSongs(
    context: Context,
    includeDeviceSongs: Boolean,
    groupByDevice: Boolean,
    selectedPlaylist: BuiltInPlaylist,
    excludeHidden: Boolean,
): Flow<List<Song>> {
    return if (includeDeviceSongs) {
        val deviceLibrary = context.observeDeviceLibrary().onStart {
            if (!groupByDevice) emit(DeviceLibrarySnapshot())
        }
        combine(deviceLibrary) { songs, device ->
            projectHomeLibrarySongs(songs, device.songIds, excludeHidden = selectedPlaylist == BuiltInPlaylist.All && excludeHidden)
        }
    } else map { it.filterNot(Song::isLocal) }
}

internal fun historySongsFlow(
    sortBy: SongSortBy,
    sortOrder: SortOrder,
    downloadedIds: Set<String> = emptySet(),
): Flow<List<Song>> {
    val recent = Database.eventTable.songsByLastPlayed()
    return when (sortBy) {
        SongSortBy.DatePlayed -> if (sortOrder == SortOrder.Descending) recent else recent.map { it.asReversed() }
        SongSortBy.Downloaded -> recent.map { homeSongsByDownload(it, sortOrder, downloadedIds) }
        SongSortBy.OnDevice -> recent
        else -> recent.combine(Database.songTable.sortAll(sortBy, sortOrder)) { played, ordered ->
            val ids = played.mapTo(HashSet(), Song::id)
            ordered.filter { it.id in ids }
        }
    }
}
