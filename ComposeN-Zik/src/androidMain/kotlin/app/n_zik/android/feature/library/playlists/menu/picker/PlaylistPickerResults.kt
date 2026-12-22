package app.n_zik.android.feature.library.playlists.menu.picker

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.feature.home.screen.library.rememberAvailableDevicePlaylistSongCounts
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.ondevice.deviceLibraryEnabled
import app.n_zik.android.data.ondevice.groupByDeviceAvailability
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.layout.modifiers.shimmerEffect

internal fun Playlist.matchesPickerQuery(query: String): Boolean =
    cleanName().contains(query, ignoreCase = true)

@Composable
internal fun PlaylistPreview.menuItemCount(): String {
    val countResource = if (playlistLinkKind(playlist.browseId) == PlaylistLinkKind.YouTubePodcast) {
        R.plurals.sync_detail_episodes
    } else {
        R.plurals.library_song_count
    }
    return pluralStringResource(countResource, songCount, songCount)
}

internal fun <T> playlistPickerResults(source: Flow<T>): Flow<Result<T>> =
    source.map { Result.success(it) }.catch { error ->
        if (error is CancellationException) throw error
        Timber.tag("PlaylistPicker").w(error, "Could not read playlist previews")
        emit(Result.failure(error))
    }

internal data class PlaylistPickerPreviews(
    val library: List<PlaylistPreview>,
    val pinnedRank: Map<Long, Int> = emptyMap(),
    val youtubeRank: Map<Long, Int> = emptyMap(),
    val deviceRank: Map<Long, Int> = emptyMap(),
)

internal class PlaylistPickerRead(
    previewResult: Result<PlaylistPickerPreviews>?,
    val devicePlaylistIds: Set<Long>,
    deviceScanPending: Boolean = false,
    val deviceSongCountOrder: SortOrder? = null,
    val retry: () -> Unit,
) {
    val result = previewResult.takeUnless { deviceScanPending && it?.isSuccess == true }
    val libraryPreviews: List<PlaylistPreview> get() = result?.getOrNull()?.library.orEmpty()
}

@Composable
internal fun rememberPlaylistPickerRead(includeDeviceSort: Boolean, deviceScanPending: Boolean): PlaylistPickerRead {
    val libraryBy by Preference.remember(Preference.HOME_LIBRARY_PLAYLIST_SORT_BY)
    val libraryOrder by Preference.remember(Preference.HOME_LIBRARY_PLAYLIST_SORT_ORDER)
    val pinnedBy by Preference.remember(Preference.HOME_LIBRARY_PINNED_PLAYLIST_SORT_BY)
    val pinnedOrder by Preference.remember(Preference.HOME_LIBRARY_PINNED_PLAYLIST_SORT_ORDER)
    val youtubeBy by Preference.remember(Preference.HOME_LIBRARY_YT_PLAYLIST_SORT_BY)
    val youtubeOrder by Preference.remember(Preference.HOME_LIBRARY_YT_PLAYLIST_SORT_ORDER)
    val deviceBy by Preference.remember(Preference.HOME_ON_DEVICE_PLAYLISTS_SORT_BY)
    val deviceOrder by Preference.remember(Preference.HOME_ON_DEVICE_PLAYLISTS_SORT_ORDER)
    val devicePlaylistIds by remember {
        Database.songPlaylistMapTable.onDeviceOnlyPlaylistIds().map { it.toSet() }
    }.collectAsStateWithLifecycle(emptySet(), context = NzikDispatchers.DATA)
    val deviceLibraryAvailable = deviceLibraryEnabled()
    val groupByDevice = deviceLibraryAvailable && (libraryBy == PlaylistSortBy.OnDevice || pinnedBy == PlaylistSortBy.OnDevice)
    val scannedPlaylistIds = if (groupByDevice) rememberAvailableDevicePlaylistSongCounts()?.keys else emptySet()
    val librarySort = libraryBy to libraryOrder
    val pinnedSort = pinnedBy to pinnedOrder
    val youtubeSort = youtubeBy to youtubeOrder
    val deviceSort = (deviceBy to deviceOrder).takeIf { includeDeviceSort && deviceBy != PlaylistSortBy.SongCount }
    val deviceSongCountOrder = deviceOrder.takeIf { includeDeviceSort && deviceBy == PlaylistSortBy.SongCount }
    var retry by remember { mutableIntStateOf(0) }
    val results = remember(librarySort, pinnedSort, youtubeSort, deviceSort, groupByDevice, scannedPlaylistIds, retry) {
        playlistPickerResults(sortedPlaylistPickerPreviews(librarySort, pinnedSort, youtubeSort, deviceSort, groupByDevice, scannedPlaylistIds.orEmpty()))
    }
    return key(retry) {
        val result by results.collectAsStateWithLifecycle<Result<PlaylistPickerPreviews>?>(
            initialValue = null,
            context = NzikDispatchers.DATA,
        )
        PlaylistPickerRead(result, devicePlaylistIds, deviceScanPending || scannedPlaylistIds == null, deviceSongCountOrder) { retry++ }
    }
}

private fun sortedPlaylistPickerPreviews(
    librarySort: Pair<PlaylistSortBy, SortOrder>,
    pinnedSort: Pair<PlaylistSortBy, SortOrder>,
    youtubeSort: Pair<PlaylistSortBy, SortOrder>,
    deviceSort: Pair<PlaylistSortBy, SortOrder>?,
    groupByDevice: Boolean,
    scannedPlaylistIds: Set<Long>,
): Flow<PlaylistPickerPreviews> {
    val sorts = (listOf(librarySort, pinnedSort, youtubeSort) + listOfNotNull(deviceSort)).distinct()
    val flows = sorts.map { sort ->
        val (sortBy, sortOrder) = sort
        if (sortBy != PlaylistSortBy.OnDevice) Database.playlistTable.sortPreviews(sortBy, sortOrder)
        else if (!groupByDevice || (sort != librarySort && sort != pinnedSort)) {
            Database.playlistTable.sortPreviews(PlaylistSortBy.Name, sortOrder)
        } else Database.playlistTable.sortPreviews(PlaylistSortBy.Name, SortOrder.Ascending).map { previews ->
            previews.groupByDeviceAvailability(sortOrder) { it.playlist.id in scannedPlaylistIds }
        }
    }
    if (flows.size == 1) return flows.single().map { PlaylistPickerPreviews(it) }
    return combine(flows) { previews ->
        val library = previews[sorts.indexOf(librarySort)]
        // Other Room views provide ordering only; membership comes from the same library snapshot.
        fun rank(sort: Pair<PlaylistSortBy, SortOrder>): Map<Long, Int> {
            val index = sorts.indexOf(sort)
            if (sort == librarySort || index < 0) return emptyMap()
            return previews[index].mapIndexed { rank, preview -> preview.playlist.id to rank }.toMap()
        }
        PlaylistPickerPreviews(library, rank(pinnedSort), rank(youtubeSort), deviceSort?.let(::rank).orEmpty())
    }
}

internal fun playlistPickerEmptyBody(
    read: PlaylistPickerRead,
    query: String,
    empty: Boolean,
): (@Composable () -> Unit)? =
    if (read.result?.isSuccess == true && empty && query.isBlank()) {
        { SearchNoResults(text = stringResource(R.string.common_empty_items)) }
    } else null

@Composable
internal fun PlaylistPickerFeedback(read: PlaylistPickerRead, query: String, empty: Boolean) {
    val result = read.result
    ShimmerSlot(result == null, placeholder = {
        Column {
            repeat(3) {
                ListMenu.Entry(
                    text = "",
                    subtitle = "",
                    loading = true,
                    icon = { Spacer(Modifier.size(32.dp).clip(uiRoundnessShape()).shimmerEffect()) },
                    trailingContent = { Spacer(Modifier.size(24.dp).clip(uiRoundnessShape()).shimmerEffect()) },
                )
            }
        }
    }) {
        if (result?.isFailure == true) ListMenu.Entry(
            text = stringResource(R.string.common_load_failed),
            subtitle = stringResource(R.string.common_action_retry),
            icon = { PlaylistPickerRetryIcon() },
            onClick = read.retry,
        ) else PlaylistPickerEmptyFeedback(query, empty)
    }
}

internal fun LazyGridScope.playlistPickerGridFeedback(
    rowFade: ShimmerRows,
    read: PlaylistPickerRead,
    query: String,
    empty: Boolean,
    modifier: Modifier,
) {
    val result = read.result
    when {
        result == null -> items(3, key = { "picker-loading-$it" }, contentType = { "loading" }) {
            LazyShimmer(rowFade) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.size(32.dp).clip(uiRoundnessShape()).shimmerEffect())
                    Spacer(Modifier.height(4.dp))
                    Spacer(Modifier.fillMaxWidth(.65f).height(12.dp).clip(uiRoundnessShape()).shimmerEffect())
                    Spacer(Modifier.height(2.dp))
                    Spacer(Modifier.fillMaxWidth(.4f).height(10.dp).clip(uiRoundnessShape()).shimmerEffect())
                }
            }
        }
        result.isFailure -> item {
            GridMenu.Entry(
                modifier = modifier,
                text = stringResource(R.string.common_load_failed),
                subtitle = stringResource(R.string.common_action_retry),
                icon = { PlaylistPickerRetryIcon() },
                onClick = read.retry,
            )
        }
        empty -> item(span = { GridItemSpan(maxLineSpan) }) {
            Column(modifier) { PlaylistPickerEmptyFeedback(query, empty) }
        }
    }
}

@Composable
private fun PlaylistPickerRetryIcon() {
    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.refresh),
            contentDescription = null,
            tint = colorPalette().accent,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun PlaylistPickerEmptyFeedback(query: String, empty: Boolean) {
    if (!empty || query.isBlank()) return
    SearchEmptyFeedback(query = query, empty = true)
    SearchEmptySpace(Modifier.height(160.dp))
}
