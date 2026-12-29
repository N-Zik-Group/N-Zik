package app.n_zik.android.feature.home.screen.library

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.PlaylistHistorySource
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.data.ondevice.groupByDeviceAvailability
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.design.state.persist.persistList
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.feature.library.options.PlaylistsType
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession

@Stable
internal class HomeLibraryPlaylistObservation(
    val itemsOnDisplay: MutableState<List<PlaylistPreview>>,
    val rows: State<List<LibraryPlaylistRow>>,
    val devicePlaylistIds: State<List<Long>?>,
    val playlistIdsWithDeviceTracks: State<Set<Long>>,
    val gridReady: Boolean,
)

/** Observes the selected source and stages search and Library projection separately. */
@Composable
internal fun observeHomeLibraryPlaylists(
    context: Context,
    previewSession: ThemePreviewSession?,
    libraryScope: HomeLibraryPlaylistScope,
    showOnDevice: Boolean,
    sort: Sort<PlaylistSortBy>,
    playlistDisplayName: (String) -> String,
): HomeLibraryPlaylistObservation {
    val playlistType = libraryScope.type
    var items by key(playlistType) { persistList<PlaylistPreview>("home/playlists/$playlistType/items") }

    val itemsOnDisplayState = key(playlistType) { persistList<PlaylistPreview>("home/playlists/$playlistType/on_display") }
    var itemsOnDisplay by itemsOnDisplayState

    val (devicePlaylistIdsState, playlistIdsWithDeviceTracksState, onDeviceSource, availableDevicePlaylistSongCounts) =
        rememberDevicePlaylists(previewSession, playlistType, showOnDevice)
    val devicePlaylistIds by devicePlaylistIdsState

    val history = playlistType == PlaylistsType.History && previewSession == null
    val sources = rememberPlaylistHistory(history)
    val scopeWithoutQuery = remember(libraryScope) { libraryScope.copy(query = "") }
    val rowsState = key(playlistType) { persistList<LibraryPlaylistRow>("home/playlists/$playlistType/rows") }
    var rows by rowsState
    val deviceSortOrder = sort.sortOrder.takeIf { sort.sortBy == PlaylistSortBy.OnDevice }
    val sortDevicePlaylistIds = rememberSortedDevicePlaylistIds(deviceSortOrder, previewSession)

    var searchDataReady by remember(playlistType, sort.sortBy, sort.sortOrder) { mutableStateOf(false) }
    var completedSearchQuery by remember(playlistType, sort.sortBy, sort.sortOrder, items) { mutableStateOf<String?>(null) }
    LaunchedEffect(playlistType, sort.sortBy, sort.sortOrder) {
        collectLibraryPreviews(previewSession, sort, deviceSortOrder) {
            items = it
            searchDataReady = true
        }
    }

    LaunchedEffect(searchDataReady, items, libraryScope.query, context, playlistType, history) {
        if (!searchDataReady) return@LaunchedEffect
        val query = libraryScope.query
        val candidates = items
        itemsOnDisplay = withContext(NzikDispatchers.DATA) {
            if (history || query.isBlank()) candidates
            else candidates.filter { libraryScope.matchesName(it.playlist.name, playlistDisplayName) }
        }
        completedSearchQuery = query
    }

    val searchReady = searchDataReady && completedSearchQuery == libraryScope.query
    val deviceIdsReady = devicePlaylistIds != null
    val deviceSongCountOrder = sort.sortOrder.takeIf { onDeviceSource && sort.sortBy == PlaylistSortBy.SongCount }
    var projectionReady by remember(
        searchReady, itemsOnDisplay, scopeWithoutQuery, deviceIdsReady, availableDevicePlaylistSongCounts,
        deviceSongCountOrder, deviceSortOrder, sortDevicePlaylistIds, sources, libraryScope.query, sort.sortBy, sort.sortOrder,
    ) {
        mutableStateOf(false)
    }
    LaunchedEffect(
        searchReady, itemsOnDisplay, scopeWithoutQuery, deviceIdsReady, availableDevicePlaylistSongCounts,
        deviceSongCountOrder, deviceSortOrder, sortDevicePlaylistIds, sources, libraryScope.query, sort.sortBy, sort.sortOrder,
    ) {
        if (sources == null || !searchReady || !deviceIdsReady ||
            availableDevicePlaylistSongCounts == null || sortDevicePlaylistIds == null
        ) {
            return@LaunchedEffect
        }
        val candidates = itemsOnDisplay
        val sortBy = sort.sortBy
        val order = sort.sortOrder
        rows = withContext(NzikDispatchers.DATA) {
            if (history) return@withContext libraryScope.historyRows(
                candidates, sources, sortBy, order, sortDevicePlaylistIds, playlistDisplayName,
            )
            scopeWithoutQuery.storedRows(
                candidates, availableDevicePlaylistSongCounts, deviceSongCountOrder,
                deviceSortOrder, sortDevicePlaylistIds, sortBy, order,
            )
        }
        projectionReady = true
    }
    val gridReady = searchReady && projectionReady
    return HomeLibraryPlaylistObservation(
        itemsOnDisplayState, rowsState, devicePlaylistIdsState, playlistIdsWithDeviceTracksState, gridReady,
    )
}

private data class DevicePlaylists(
    val ids: State<List<Long>?>,
    val withDeviceTracks: State<Set<Long>>,
    val onDeviceSource: Boolean,
    val availableCounts: Map<Long, Int>?,
)

@Composable
private fun rememberDevicePlaylists(
    previewSession: ThemePreviewSession?,
    playlistType: PlaylistsType,
    showOnDevice: Boolean,
): DevicePlaylists {
    val devicePlaylistIdsState = remember(previewSession) {
        if (previewSession != null) flowOf(emptyList())
        else Database.songPlaylistMapTable.onDeviceOnlyPlaylistIds()
    }.collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)
    val playlistIdsWithDeviceTracksState = remember(previewSession) {
        if (previewSession != null) flowOf(emptySet<Long>())
        else Database.songPlaylistMapTable.playlistIdsWithDeviceTracks().map { it.toSet() }
    }.collectAsStateWithLifecycle(emptySet(), context = NzikDispatchers.DATA)
    val onDeviceSource = showOnDevice && playlistType == PlaylistsType.OnDevice && previewSession == null
    val availableDevicePlaylistSongCounts =
        if (onDeviceSource) rememberAvailableDevicePlaylistSongCounts() else emptyMap()
    return DevicePlaylists(
        devicePlaylistIdsState, playlistIdsWithDeviceTracksState, onDeviceSource, availableDevicePlaylistSongCounts,
    )
}

@Composable
private fun rememberSortedDevicePlaylistIds(
    deviceSortOrder: SortOrder?,
    previewSession: ThemePreviewSession?,
): Set<Long>? = if (deviceSortOrder != null && previewSession == null) {
    rememberAvailableDevicePlaylistSongCounts()?.keys
} else emptySet()

@Composable
private fun rememberPlaylistHistory(history: Boolean): List<PlaylistHistorySource>? =
    if (history) {
        remember { Database.eventTable.historyPlaylistSources().distinctUntilChanged() }
            .collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA).value
    } else emptyList()

private suspend fun collectLibraryPreviews(
    previewSession: ThemePreviewSession?,
    sort: Sort<PlaylistSortBy>,
    deviceSortOrder: SortOrder?,
    publish: (List<PlaylistPreview>) -> Unit,
) {
    if (previewSession != null) {
        val demoPlaylists = ThemePreviewDemo.playlists
        publish(sort.sortOrder.applyTo(when (sort.sortBy) {
            PlaylistSortBy.Name -> demoPlaylists.sortedBy { it.playlist.name }
            PlaylistSortBy.SongCount -> demoPlaylists.sortedBy { it.songCount }
            else -> demoPlaylists
        }))
        return
    }
    Database.playlistTable
        .sortPreviews(sort.sortBy, if (deviceSortOrder != null) SortOrder.Ascending else sort.sortOrder)
        .distinctUntilChanged()
        .flowOn(NzikDispatchers.DATA)
        .collect { publish(it) }
}

private fun HomeLibraryPlaylistScope.storedRows(
    candidates: List<PlaylistPreview>,
    availableDevicePlaylistSongCounts: Map<Long, Int>,
    deviceSongCountOrder: SortOrder?,
    deviceSortOrder: SortOrder?,
    sortDevicePlaylistIds: Set<Long>,
    sortBy: PlaylistSortBy,
    order: SortOrder,
): List<LibraryPlaylistRow> {
    val visibleRows = visible(
        candidates, availableDevicePlaylistSongCounts.keys,
        historyPlaylistIds = if (type == PlaylistsType.History) {
            ThemePreviewDemo.playlists.map { it.playlist.id }
        } else emptyList(),
        lastPlayedOrder = order.takeIf { sortBy == PlaylistSortBy.LastPlayed },
    )
    val stored = if (type == PlaylistsType.OnDevice) {
        projectDevicePlaylistPreviews(visibleRows, availableDevicePlaylistSongCounts, deviceSongCountOrder)
    } else if (deviceSortOrder != null) {
        visibleRows.groupByDeviceAvailability(deviceSortOrder) { it.playlist.id in sortDevicePlaylistIds }
    } else visibleRows
    return stored.map(LibraryPlaylistRow::Stored)
}
