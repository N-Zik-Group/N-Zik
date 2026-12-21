package app.n_zik.android.components.ui.screens.home.album

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import app.n_zik.android.components.menu.sort.Sort
import app.n_zik.android.components.settings.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.components.settings.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.components.tab.controls.Search
import app.n_zik.android.components.ui.loading.forceLoadingShimmerPreview
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.queries.sortDisliked
import app.n_zik.android.core.database.queries.sortHistory
import app.n_zik.android.core.ondevice.DeviceLibraryResults
import app.n_zik.android.core.ondevice.groupByDeviceAvailability
import app.n_zik.android.core.ondevice.isDeviceAlbumId
import app.n_zik.android.core.ondevice.observeDeviceLibrary
import app.n_zik.android.enums.library.AlbumSortBy
import app.n_zik.android.enums.library.AlbumsType
import app.n_zik.android.enums.library.FilterBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.utils.coroutines.NzikDispatchers

internal data class HomeAlbumObservation(
    val groups: Set<String>?,
    val gridReady: Boolean,
    val forceShimmer: Boolean,
)

@Composable
internal fun observeHomeAlbums(
    context: Context,
    preview: ThemePreviewSession?,
    lifecycleOwner: LifecycleOwner,
    profile: String,
    albumType: AlbumsType,
    sourceFilter: FilterBy,
    includeDeviceGroups: Boolean,
    sort: Sort<AlbumSortBy>,
    search: Search,
    itemsToFilterState: MutableState<List<Album>>,
    itemsState: MutableState<List<Album>>,
    itemsOnDisplayState: MutableState<List<Album>>,
): HomeAlbumObservation {
    var itemsToFilter by itemsToFilterState
    var items by itemsState
    var itemsOnDisplay by itemsOnDisplayState

    var eligibleDeviceGroups by remember(profile) {
        mutableStateOf(if (preview == null) DeviceLibraryResults.current(profile)?.albumIds else emptySet())
    }
    LaunchedEffect(context, lifecycleOwner, profile, includeDeviceGroups, preview) {
        if (preview != null || !includeDeviceGroups) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            context.observeDeviceLibrary().collect { eligibleDeviceGroups = it.albumIds }
        }
    }

    sort.onDeviceCriterionAvailable = includeDeviceGroups && sourceFilter != FilterBy.YoutubeLibrary &&
        albumType != AlbumsType.OnDevice
    val deviceSortOrder = sort.sortOrder.takeIf { sort.sortBy == AlbumSortBy.OnDevice }
    val databaseOrder = if (deviceSortOrder != null) SortOrder.Ascending else sort.sortOrder
    var searchDataReady by remember(sort.sortBy, sort.sortOrder, albumType) { mutableStateOf(false) }
    val groupsReady = (albumType != AlbumsType.OnDevice && deviceSortOrder == null) || eligibleDeviceGroups != null
    val forceShimmer = forceLoadingShimmerPreview()
    LaunchedEffect(sort.sortBy, sort.sortOrder, albumType, includeDeviceGroups) {
        if (preview != null) {
            val demoItems = ThemePreviewDemo.albums
            itemsToFilter = sort.sortOrder.applyTo(when (sort.sortBy) {
                AlbumSortBy.Title -> demoItems.sortedBy { it.title.orEmpty() }
                AlbumSortBy.Artist -> demoItems.sortedBy { it.authorsText.orEmpty() }
                AlbumSortBy.Year -> demoItems.sortedBy { it.year.orEmpty() }
                AlbumSortBy.Songs, AlbumSortBy.Duration -> demoItems.sortedBy { ThemePreviewDemo.songsForAlbum(it.id).size }
                else -> demoItems
            })
            searchDataReady = true
            return@LaunchedEffect
        }
        when ( albumType ) {
            AlbumsType.Favorites -> Database.albumTable.sortBookmarked(
                sort.sortBy, databaseOrder, includeDeviceGroups = includeDeviceGroups,
            )
            AlbumsType.Library, AlbumsType.OnDevice -> Database.albumTable.sortInLibrary(
                sort.sortBy, databaseOrder, includeDeviceGroups = includeDeviceGroups,
            )
            AlbumsType.History -> Database.albumTable.sortHistory(sort.sortBy, databaseOrder)
            AlbumsType.Disliked -> Database.albumTable.sortDisliked(sort.sortBy, databaseOrder)
        }.flowOn(NzikDispatchers.DATA).collect {
            itemsToFilter = it
            searchDataReady = true
        }
    }
    val groups = eligibleDeviceGroups
    var baseReady by remember(searchDataReady, groupsReady, itemsToFilter, albumType, sourceFilter, groups, includeDeviceGroups, deviceSortOrder) {
        mutableStateOf(false)
    }
    LaunchedEffect(searchDataReady, groupsReady, itemsToFilter, albumType, sourceFilter, groups, includeDeviceGroups, deviceSortOrder) {
        if (!searchDataReady || !groupsReady) return@LaunchedEffect
        val type = albumType
        val source = sourceFilter
        val candidates = itemsToFilter
        items = withContext(NzikDispatchers.DATA) {
            val visible = candidates.filter { item ->
                when {
                    type != AlbumsType.OnDevice && type != AlbumsType.Disliked && item.dislikedAt != null -> false
                    isDeviceAlbumId(item.id) -> includeDeviceGroups && item.id in groups.orEmpty()
                    type == AlbumsType.OnDevice -> false
                    else -> when (source) {
                        FilterBy.All -> true
                        FilterBy.YoutubeLibrary -> item.isYoutubeAlbum
                        else -> !item.isYoutubeAlbum
                    }
                }
            }
            if (deviceSortOrder != null) visible.groupByDeviceAvailability(deviceSortOrder) { it.id in groups.orEmpty() }
            else visible
        }
        baseReady = true
    }
    var completedSearchQuery by remember(baseReady, items) { mutableStateOf<String?>(null) }
    LaunchedEffect(baseReady, items, search.filterQuery) {
        if (!baseReady) return@LaunchedEffect
        val query = search.filterQuery
        val candidates = items
        itemsOnDisplay = withContext(NzikDispatchers.DATA) {
            candidates.filter { it.title?.contains(query, true) == true ||
                    it.year?.contains(query, true) == true ||
                    it.authorsText?.contains(query, true) == true
            }.distinctBy(Album::id)
        }
        completedSearchQuery = query
    }
    val gridReady = baseReady && completedSearchQuery == search.filterQuery
    return HomeAlbumObservation(groups, gridReady, forceShimmer)
}
