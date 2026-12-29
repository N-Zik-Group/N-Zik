package app.n_zik.android.feature.library.playlists.local.screen.tracks

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.isYouTubePlaylistSource
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.submission.completedDownloadRequestIds
import app.n_zik.android.data.ondevice.DeviceLibraryResults
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.observeDeviceLibrary
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.feature.library.playlists.local.screen.actions.PlaylistSongsSort
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal

@Composable
internal fun observeLocalPlaylist(
    playlistId: Long,
    preview: ThemePreviewSession?,
): State<Result<Playlist?>?> = remember(playlistId, preview) {
        val source = if (preview != null) {
            flowOf(Playlist(id = playlistId, name = "Sunday Headphones"))
        } else {
            Database.playlistTable.findById(playlistId)
        }
        source.map { Result.success(it) }
    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

internal data class LocalPlaylistObservation(
    val loadedItemsState: State<List<Song>?>,
    val scanState: State<DeviceLibrarySnapshot?>,
    val items: List<Song>,
    val playlistTracks: List<Song>,
    val deviceOnlyPlaylist: Boolean,
    val hasDeviceTracks: Boolean,
    val profileOwner: ProfileStorageIdentity?,
    val deviceSortOrder: SortOrder?,
    val needsDeviceScan: Boolean,
    val sortPreferenceKey: String,
)

@Composable
internal fun observeLocalPlaylistTracks(
    context: Context,
    playlistId: Long,
    playlist: Playlist?,
    preview: ThemePreviewSession?,
    sort: PlaylistSongsSort,
    isRewindPlaylist: Boolean,
    deviceLibraryAvailable: Boolean,
    onDeviceOnly: Boolean,
    onNoDeviceTracks: () -> Unit,
): LocalPlaylistObservation {
    sort.onDeviceCriterionAvailable = deviceLibraryAvailable && !onDeviceOnly && playlist != null &&
        !isYouTubePlaylistSource(playlist.browseId, playlist.isYoutubePlaylist)
    val deviceSortOrder = sort.sortOrder.takeIf { sort.sortBy == PlaylistSongSortBy.OnDevice }

    val loadedItemsState = remember(sort.sortBy, sort.sortOrder, preview) {
        playlistTrackFlow(playlistId, preview, sort, deviceSortOrder)
    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    val loadedItems by loadedItemsState
    val playlistTracks = loadedItems.orEmpty()
    val hasDeviceTracks = playlistTracks.any { it.isLocal }
    val deviceOnlyPlaylist = playlistTracks.isNotEmpty() && playlistTracks.all { it.isLocal }
    LaunchedEffect(loadedItems, hasDeviceTracks, deviceLibraryAvailable) {
        if (!deviceLibraryAvailable || (loadedItems != null && !hasDeviceTracks)) onNoDeviceTracks()
    }
    val profile = getActiveProfile(context)
    val profileOwner = boundProcessStorageIdentity()
    val needsDeviceScan = onDeviceOnly || deviceSortOrder != null
    val scanState = remember(context, profile, needsDeviceScan) {
        if (needsDeviceScan) context.observeDeviceLibrary() else flowOf(null)
    }.collectAsStateWithLifecycle(DeviceLibraryResults.current(profile))
    val scan by scanState
    val sourceTracks = loadedItems
    val sourceScan = scan
    val items = remember(sourceTracks, sourceScan, onDeviceOnly, deviceSortOrder) {
        val songs = sourceTracks.orEmpty()
        val availableIds = sourceScan?.songIds.orEmpty()
        if (onDeviceOnly) songs.filter { it.isLocal && it.id in availableIds } else songs
    }
    val sortPreferenceKey = "PlaylistSongsSortBy_$playlistId"
    LaunchedEffect(playlist, playlistTracks, preview) {
        applyInitialSort(context, playlist, playlistTracks, preview, sortPreferenceKey, isRewindPlaylist, sort)
    }
    return LocalPlaylistObservation(
        loadedItemsState, scanState, items, playlistTracks, deviceOnlyPlaylist,
        hasDeviceTracks, profileOwner, deviceSortOrder, needsDeviceScan, sortPreferenceKey,
    )
}

private fun playlistTrackFlow(
    playlistId: Long,
    preview: ThemePreviewSession?,
    sort: PlaylistSongsSort,
    deviceSortOrder: SortOrder?,
): Flow<List<Song>> {
    if (preview != null) return flowOf(ThemePreviewDemo.queue)
    if (sort.sortBy == PlaylistSongSortBy.Downloaded) return downloadedTrackFlow(playlistId, sort.sortOrder)
    return Database.songPlaylistMapTable
        .sortSongs(playlistId, sort.sortBy, if (deviceSortOrder != null) SortOrder.Ascending else sort.sortOrder)
        .flowOn(NzikDispatchers.DATA)
        .distinctUntilChanged()
}

private fun downloadedTrackFlow(playlistId: Long, sortOrder: SortOrder): Flow<List<Song>> {
    val completedIds = MyDownloadHelper.visibleDownloads
        .map { it.completedDownloadRequestIds() }
        .distinctUntilChanged()
    return Database.songPlaylistMapTable
        .sortSongs(playlistId, PlaylistSongSortBy.Title, SortOrder.Ascending)
        .combine(completedIds) { list, downloaded ->
            if (sortOrder == SortOrder.Ascending) {
                list.sortedByDescending { it.id in downloaded }
            } else {
                list.sortedBy { it.id in downloaded }
            }
        }
        .flowOn(NzikDispatchers.DATA)
        .distinctUntilChanged()
}

private fun applyInitialSort(
    context: Context,
    playlist: Playlist?,
    playlistTracks: List<Song>,
    preview: ThemePreviewSession?,
    sortPreferenceKey: String,
    isRewindPlaylist: Boolean,
    sort: PlaylistSongsSort,
) {
    if (preview != null || playlist == null || playlistTracks.isEmpty()) return
    if (context.preferences.contains(sortPreferenceKey)) return
    val initialSort = defaultPlaylistSongSort(playlist.browseId, isRewindPlaylist, playlistTracks)
    if (initialSort != PlaylistSongSortBy.Title) sort.sortBy = initialSort
}

internal fun defaultPlaylistSongSort(
    browseId: String?,
    isRewind: Boolean,
    songs: List<Song> = emptyList(),
): PlaylistSongSortBy = when {
    isRewind -> PlaylistSongSortBy.RewindTop
    browseId == "SPOTIFY_IMPORT" || browseId?.startsWith("SPOTIFY_IMPORT_") == true ||
        browseId == "RIPLAY_IMPORT" || browseId?.startsWith("RIPLAY_IMPORT_") == true ||
        songs.any { it.totalPlayTimeMs == 1L } -> PlaylistSongSortBy.Custom
    else -> PlaylistSongSortBy.Title
}
