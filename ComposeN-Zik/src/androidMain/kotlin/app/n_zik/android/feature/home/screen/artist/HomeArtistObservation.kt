package app.n_zik.android.feature.home.screen.artist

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
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.queries.sortDisliked
import app.n_zik.android.data.database.queries.sortHistory
import app.n_zik.android.data.ondevice.DeviceLibraryResults
import app.n_zik.android.data.ondevice.groupByDeviceAvailability
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.data.ondevice.observeDeviceLibrary
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.feature.library.options.ArtistsType
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Artist
import app.n_zik.android.core.coroutines.NzikDispatchers

internal data class HomeArtistObservation(
    val groups: Set<String>?,
    val gridReady: Boolean,
    val forceShimmer: Boolean,
)

@Composable
internal fun observeHomeArtists(
    context: Context,
    preview: ThemePreviewSession?,
    lifecycleOwner: LifecycleOwner,
    profile: String,
    artistType: ArtistsType,
    sourceFilter: FilterBy,
    includeDeviceGroups: Boolean,
    sort: Sort<ArtistSortBy>,
    search: Search,
    itemsToFilterState: MutableState<List<Artist>>,
    itemsState: MutableState<List<Artist>>,
    itemsOnDisplayState: MutableState<List<Artist>>,
): HomeArtistObservation {
    var itemsToFilter by itemsToFilterState
    var items by itemsState
    var itemsOnDisplay by itemsOnDisplayState

    var eligibleDeviceGroups by remember(profile) {
        mutableStateOf(if (preview == null) DeviceLibraryResults.current(profile)?.artistIds else emptySet())
    }
    LaunchedEffect(context, lifecycleOwner, profile, includeDeviceGroups, preview) {
        if (preview != null || !includeDeviceGroups) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            context.observeDeviceLibrary().collect { eligibleDeviceGroups = it.artistIds }
        }
    }

    sort.onDeviceCriterionAvailable = includeDeviceGroups && sourceFilter != FilterBy.YoutubeLibrary &&
        artistType != ArtistsType.OnDevice
    val deviceSortOrder = sort.sortOrder.takeIf { sort.sortBy == ArtistSortBy.OnDevice }
    val databaseOrder = if (deviceSortOrder != null) SortOrder.Ascending else sort.sortOrder
    var searchDataReady by remember(sort.sortBy, sort.sortOrder, artistType) { mutableStateOf(false) }
    val groupsReady = (artistType != ArtistsType.OnDevice && deviceSortOrder == null) || eligibleDeviceGroups != null
    val forceShimmer = forceLoadingShimmerPreview()
    LaunchedEffect(sort.sortBy, sort.sortOrder, artistType, includeDeviceGroups) {
        if (preview != null) {
            val demoItems = ThemePreviewDemo.artists
            itemsToFilter = sort.sortOrder.applyTo(when (sort.sortBy) {
                ArtistSortBy.Name -> demoItems.sortedBy { it.name.orEmpty() }
                else -> demoItems
            })
            searchDataReady = true
            return@LaunchedEffect
        }
        when( artistType ) {
            ArtistsType.Favorites -> Database.artistTable.sortFollowing(
                sort.sortBy, databaseOrder, includeDeviceGroups = includeDeviceGroups,
            )
            ArtistsType.Library, ArtistsType.OnDevice -> Database.artistTable.sortInLibrary(
                sort.sortBy, databaseOrder, includeDeviceGroups = includeDeviceGroups,
            )
            ArtistsType.History -> Database.artistTable.sortHistory(sort.sortBy, databaseOrder)
            ArtistsType.Disliked -> Database.artistTable.sortDisliked(sort.sortBy, databaseOrder)
        }.flowOn(NzikDispatchers.DATA).collect {
            itemsToFilter = it
            searchDataReady = true
        }
    }
    val groups = eligibleDeviceGroups
    var baseReady by remember(searchDataReady, groupsReady, itemsToFilter, artistType, sourceFilter, groups, includeDeviceGroups, deviceSortOrder) {
        mutableStateOf(false)
    }
    LaunchedEffect(searchDataReady, groupsReady, itemsToFilter, artistType, sourceFilter, groups, includeDeviceGroups, deviceSortOrder) {
        if (!searchDataReady || !groupsReady) return@LaunchedEffect
        val type = artistType
        val source = sourceFilter
        val candidates = itemsToFilter
        items = withContext(NzikDispatchers.DATA) {
            val visible = candidates.filter { item ->
                when {
                    type != ArtistsType.OnDevice && type != ArtistsType.Disliked && item.dislikedAt != null -> false
                    isDeviceArtistId(item.id) -> includeDeviceGroups && item.id in groups.orEmpty()
                    type == ArtistsType.OnDevice -> false
                    else -> when (source) {
                        FilterBy.All -> true
                        FilterBy.YoutubeLibrary -> item.isYoutubeArtist
                        else -> !item.isYoutubeArtist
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
            candidates.filter { it.name?.contains(query, true) == true }.distinctBy(Artist::id)
        }
        completedSearchQuery = query
    }
    val gridReady = baseReady && completedSearchQuery == search.filterQuery
    return HomeArtistObservation(groups, gridReady, forceShimmer)
}
