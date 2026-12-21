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
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.observeDeviceLibrary
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.hasAvailableStreamingEntry
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatchedImport
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle
import app.n_zik.android.core.formatting.durationTextToMillis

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

    val retrievedSongs = when( builtInPlaylist ) {
        BuiltInPlaylist.All, BuiltInPlaylist.Disliked -> {
            val dislikedOnly = builtInPlaylist == BuiltInPlaylist.Disliked
            if (songSort.sortBy == SongSortBy.Downloaded) {
                Database.songTable
                    .sortAll(
                        SongSortBy.Title, SortOrder.Ascending,
                        excludeHidden = excludeHidden && !includeDeviceSongs, dislikedOnly = dislikedOnly,
                    )
                    .map { it.sortByDownload() }
            } else {
                Database.songTable.sortAll(
                    songSort.sortBy, databaseOrder,
                    excludeHidden = excludeHidden && !includeDeviceSongs, dislikedOnly = dislikedOnly,
                )
            }
        }

        BuiltInPlaylist.History -> historySongsFlow(songSort.sortBy, databaseOrder, downloadedIds)

        BuiltInPlaylist.Downloaded -> {
            Database.songTable.sortAll(songSort.sortBy, songSort.sortOrder)
                .filterCompletedDownloads(snapshotFlow { completedDownloads() })
        }

        BuiltInPlaylist.Offline -> if (binder == null) flowOf(emptyList()) else {
            Database.songTable.cachedCandidates(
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
                if (songSort.sortBy == SongSortBy.Downloaded) cachedSongs.sortByDownload() else cachedSongs
            }
        }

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
    val librarySongs = if (includeDeviceSongs) {
        val deviceLibrary = context.observeDeviceLibrary().onStart {
            if (!groupByDevice) emit(DeviceLibrarySnapshot())
        }
        retrievedSongs.combine(deviceLibrary) { songs, device ->
            projectHomeLibrarySongs(songs, device.songIds, excludeHidden = selectedPlaylist == BuiltInPlaylist.All && excludeHidden)
        }
    } else retrievedSongs.map { it.filterNot(Song::isLocal) }

    return librarySongs.map { songs ->
        val selected = when (sourceFilter) {
            FilterBy.All -> songs
            FilterBy.YoutubeLibrary -> songs.filter { it.isYoutubeSong }
            FilterBy.Local -> songs.filterNot { it.isYoutubeSong }
        }
        when (selectedPlaylist) {
            BuiltInPlaylist.Disliked -> selected
            BuiltInPlaylist.Top -> {
                val ranked = selected.eligibleTopSongs(topLimit, excludeSongWithDurationLimit, parentalControl)
                if (songSort.sortBy == SongSortBy.Downloaded) ranked.sortByDownload() else ranked
            }
            else -> selected.filter { it.likedAt != -1L }
        }
    }
}

internal fun List<Song>.eligibleTopSongs(limit: Int, duration: DurationInMinutes, parentalControl: Boolean): List<Song> =
    asSequence().filter { song ->
        song.title.isNotBlank() && !song.isUnmatchedImport && song.likedAt != -1L &&
            (!parentalControl || !song.title.isExplicitPlaybackTitle()) &&
            (duration == DurationInMinutes.Disabled ||
                song.durationText?.let { durationTextToMillis(it) < duration.asMillis } == true)
    }.take(limit).toList()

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
