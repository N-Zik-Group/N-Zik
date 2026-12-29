package app.n_zik.android.feature.history.screen.list

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.util.fastDistinctBy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import timber.log.Timber
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.ext.EventWithSong
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.data.ondevice.observeDeviceLibrary
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.items.rememberSongRowMetadataFlow
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.history.screen.activity.HistoryActivity
import app.n_zik.android.feature.history.screen.activity.displaySourceTitle
import app.n_zik.android.feature.history.screen.activity.historyActivities
import app.n_zik.android.feature.history.screen.local.projectLocalHistory
import app.n_zik.android.feature.history.screen.online.OnlineHistoryRow
import app.n_zik.android.feature.history.screen.online.YouTubeHistoryState
import app.n_zik.android.feature.history.screen.online.visibleInOnlineHistory
import app.n_zik.android.feature.library.options.HistorySortOrder
import app.n_zik.android.feature.library.options.HistoryType
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.feature.search.components.bar.matchesCollectionSearch
import app.n_zik.android.models.Song
import app.n_zik.innertube.requests.library.HistoryPage

internal class LocalHistoryData(
    val status: HistoryLoadStatus,
    val events: Map<out String?, List<EventWithSong>>,
    val activities: List<HistoryActivity>,
    val filteredEvents: Map<out String?, List<EventWithSong>>,
    val visibleActivity: List<HistoryActivity>,
) {
    val empty get() = events.isEmpty() && activities.isEmpty()
}

@Composable
internal fun rememberLocalHistoryData(
    sort: Sort<HistorySortOrder>,
    showActivity: Boolean,
    parentalControlEnabled: Boolean,
    localHistoryRetry: Int,
    query: String,
): LocalHistoryData {
    val context = LocalContext.current
    val deviceSort = sort.sortBy == HistorySortOrder.OnDevice
    val eventResults = remember(sort.sortBy, sort.sortOrder, parentalControlEnabled, showActivity) {
        val deviceIds = if (deviceSort) context.observeDeviceLibrary().map { it.songIds }
            else flowOf(emptySet())
        Database.eventTable
                .allWithSong()
                .distinctUntilChanged()
                .combine(deviceIds) { list, availableIds ->
                    projectLocalHistory(context, list, availableIds, sort, parentalControlEnabled)
                }
                .combine(if (showActivity) Database.historyAdditions() else flowOf(emptyList())) { grouped, additions ->
                    val rows = if (!showActivity) emptyList() else historyActivities(
                        grouped.values.flatten(),
                        additions,
                        parental = parentalControlEnabled,
                    )
                    Result.success(grouped to if (sort.sortOrder == SortOrder.Ascending) rows.asReversed() else rows)
                }
                .catch { error ->
                    Timber.tag("History").w(error, "Unable to read listening history")
                    emit(Result.failure(error))
                }
    }
    val loadedEvents by key(localHistoryRetry, showActivity, parentalControlEnabled) {
        eventResults.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    }
    val events = loadedEvents?.getOrNull()?.first.orEmpty()
    val activities = loadedEvents?.getOrNull()?.second.orEmpty()
    val visibleActivity = remember(context, activities, query) {
        if (query.isBlank()) activities else activities.filter { row ->
            row.displaySourceTitle(context)?.contains(query, ignoreCase = true) == true || row.songs.any { it.matchesCollectionSearch(query) }
        }
    }
    val filteredEvents = remember(events, query, deviceSort) {
        events.mapValues { (_, details) ->
            val rows = if (deviceSort) details else details.fastDistinctBy { it.song.id }
            rows.filter { it.song.matchesCollectionSearch(query) }
        }.filterValues { it.isNotEmpty() }
    }
    return LocalHistoryData(localHistoryStatus(loadedEvents), events, activities, filteredEvents, visibleActivity)
}

internal class OnlineHistoryData(
    val ids: List<String>,
    val stored: Map<String, Song>,
    val credits: State<Map<String, List<Info>>>,
    val waitingForMarkers: Boolean,
    val filtered: List<Pair<String, List<OnlineHistoryRow>>>,
)

@OptIn(UnstableApi::class)
@Composable
internal fun rememberOnlineHistoryData(
    historyPage: HistoryPage?,
    parentalControlEnabled: Boolean,
    query: String,
): OnlineHistoryData {
    val onlineHistorySections = remember(historyPage) {
        historyPage?.sections.orEmpty().map { section ->
            section.title to section.events.map { event ->
                OnlineHistoryRow(event, event.song.asMediaItem.fromSurface(PlaybackSurface.History))
            }.filter { it.mediaItem.mediaId.isNotEmpty() }
        }
    }
    val onlineHistoryIds = remember(onlineHistorySections) {
        onlineHistorySections.flatMap { (_, songs) -> songs.map { it.mediaItem.mediaId } }.distinct()
    }
    val historyMetadata by key(historyPage, onlineHistoryIds, parentalControlEnabled) {
        rememberSongRowMetadataFlow(onlineHistoryIds)
            .collectAsStateWithLifecycle<Map<String, Song>?>(null, context = NzikDispatchers.DATA)
    }
    val storedOnlineHistorySongs = historyMetadata.orEmpty()
    val waitingForMarkers = parentalControlEnabled && onlineHistoryIds.isNotEmpty() && historyMetadata == null
    val onlineHistoryCredits = rememberSongRowArtistCredits(onlineHistoryIds)
    val filteredHistorySections = remember(onlineHistorySections, historyMetadata, parentalControlEnabled, query) {
        onlineHistorySections.map { (title, songs) ->
            title to songs.filter { row ->
                val mediaItem = row.mediaItem
                if (!mediaItem.visibleInOnlineHistory(parentalControlEnabled, historyMetadata)) return@filter false
                query.isBlank() || resolveSongDisplayMetadata(
                    mediaItem.asSong, storedOnlineHistorySongs[mediaItem.mediaId],
                ).matchesCollectionSearch(query)
            }
        }.filter { (_, songs) -> songs.isNotEmpty() }
    }
    return OnlineHistoryData(onlineHistoryIds, storedOnlineHistorySongs, onlineHistoryCredits, waitingForMarkers, filteredHistorySections)
}

internal class HistoryData(
    val type: HistoryType,
    val activity: Boolean,
    val local: LocalHistoryData,
    val online: OnlineHistoryData,
    val youtube: YouTubeHistoryState,
) {
    val noMatches = when (type) {
        HistoryType.History -> if (activity) local.visibleActivity.isEmpty() else local.filteredEvents.isEmpty()
        HistoryType.YTMHistory -> online.filtered.isEmpty()
    }
    val noRows = if (type == HistoryType.History) local.empty else online.filtered.isEmpty()
    val status = when (type) {
        HistoryType.History -> local.status
        HistoryType.YTMHistory -> onlineHistoryStatus(
            hasPage = youtube.page != null,
            refreshing = youtube.isLoading,
            failed = youtube.didRefreshFail,
            waitingForMarkers = online.waitingForMarkers,
        )
    }
    fun offline(isOnline: Boolean, forceShimmer: Boolean) =
        status.loading && type == HistoryType.YTMHistory && !isOnline && !forceShimmer
}
