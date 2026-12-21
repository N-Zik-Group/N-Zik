@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.home.screen.artist

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import sh.calvin.reorderable.rememberReorderableLazyGridState
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.visibleHomeToolbarIds
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.feature.library.artists.menu.LocalArtistItemMenu
import app.n_zik.android.feature.library.playlists.menu.actions.playlistActionsAnchor
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Randomizer
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.feature.home.screen.grid.HomeGridFloatingActions
import app.n_zik.android.feature.home.screen.grid.rememberHomeFilteredGrid
import app.n_zik.android.feature.home.screen.header.HomeCollapsingHeader
import app.n_zik.android.feature.home.screen.header.rememberHomeHeaderConnection
import app.n_zik.android.feature.home.screen.ondevice.DeviceLibraryPullRefresh
import app.n_zik.android.feature.home.screen.HomeChromeLayout
import app.n_zik.android.feature.home.screen.HomePlaceholderCount
import app.n_zik.android.design.state.persist.persistList
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.ondevice.deviceLibraryEnabled
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.feature.library.options.ArtistsType
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Artist
import app.n_zik.android.feature.library.playlists.components.PositionLock
import app.n_zik.android.design.items.ArtistItemPlaceholder
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.settings.Preference.HOME_ARTIST_ITEM_SIZE
import app.n_zik.android.data.youtube.provenance.YouTubeArtistProvenance
import app.n_zik.android.data.settings.artistTypeKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.filterByKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.homeArtistsOrderKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showFavoritesArtistKey
import app.n_zik.android.data.settings.showHistoryArtistsKey
import app.n_zik.android.data.settings.showOnDeviceArtistsKey

@ExperimentalMaterial3Api
@UnstableApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@Composable
fun HomeArtists(
    navController: NavController,
    onArtistClick: (Artist) -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    topContentInsetProvider: () -> Dp = { 0.dp },
    scrollContentInsetProvider: () -> Dp = topContentInsetProvider,
) {
    val (colorPalette, typography) = LocalAppearance.current
    val menuState = LocalMenuState.current
    val binder = LocalPlayerServiceBinder.current
    val coroutineScope = rememberCoroutineScope()

    var artistType by rememberPreference(artistTypeKey, ArtistsType.Library )
    val lazyGridState = rememberLazyGridState()
    val headerOffsetState = rememberSaveable { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var filterBy by rememberPreference(filterByKey, FilterBy.All)


    val itemsState = key(artistType) { persistList<Artist>( "home/artists/$artistType/items") }
    val items by itemsState
    val itemsToFilterState = key(artistType) { persistList<Artist>( "home/artists/$artistType/itemsToFilter" ) }

    val itemsOnDisplayState = key(artistType) { persistList<Artist>( "home/artists/$artistType/on_display" ) }
    var itemsOnDisplay by itemsOnDisplayState

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    val search = Search.forHome()
    val itemSelector = ItemSelector<Artist>()

    val sort = homeArtistSort(artistType)
    val positionLock = remember( sort.sortOrder ) { PositionLock(sort.sortOrder) }

    val itemSize = ItemSize.init( HOME_ARTIST_ITEM_SIZE )

    fun actionTargets() = itemSelector.actionTargets(itemsOnDisplay, Artist::id, Artist::id, selectionOrder = true)
    val randomizer = object: Randomizer<Artist> {
        override fun getItems(): List<Artist> = actionTargets()
        override fun onClick(index: Int) {
            getItems().getOrNull(index)?.let(onArtistClick)
        }
    }

    val showOnDeviceTab by rememberPreference(showOnDeviceArtistsKey, true)
    val deviceLibraryAvailable = deviceLibraryEnabled()
    val showOnDevice = deviceLibraryAvailable && showOnDeviceTab
    val onDeviceLabel = stringResource(R.string.library_on_device_title)
    val showFavoritesArtist by rememberPreference(showFavoritesArtistKey, true)
    val showDislikedArtist by rememberPreference(excludeDislikedArtistsKey, DislikeMode.Enabled)
    val homeArtistsOrderPref by rememberPreference(homeArtistsOrderKey, "")

    val showHistory by rememberPreference(showHistoryArtistsKey, true)
    val order = remember(homeArtistsOrderPref) { HomeArtistsSettingsDialog.parseOrder(homeArtistsOrderPref) }
    val chips = mapOf(
        "all" to (ArtistsType.Library to stringResource(R.string.common_option_all)),
        "favorites" to (ArtistsType.Favorites to stringResource(R.string.library_favorites_title)).takeIf { showFavoritesArtist },
        "disliked" to (ArtistsType.Disliked to stringResource(R.string.library_disliked_title)).takeIf { showDislikedArtist.isEnabled },
        "on_device" to (ArtistsType.OnDevice to onDeviceLabel).takeIf { showOnDevice },
        "history" to (ArtistsType.History to stringResource(R.string.library_history_title)).takeIf { showHistory },
    )
    val buttonsList = order.mapNotNull(chips::get)

    LaunchedEffect(buttonsList, artistType) {
        if (buttonsList.none { it.first == artistType }) artistType = ArtistsType.Library
    }

    val showYouTubeOrigin by YouTubeArtistProvenance.showOrigin.collectAsStateWithLifecycle()
    val sourceFilter = if (showYouTubeOrigin) filterBy else FilterBy.All
    val includeDeviceGroups = deviceLibraryAvailable &&
        (artistType == ArtistsType.OnDevice || sourceFilter != FilterBy.YoutubeLibrary)

    val context = LocalContext.current
    val preview = LocalThemePreview.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val profile = getActiveProfile(context)
    val (groups, gridReady, forceShimmer) = observeHomeArtists(
        context = context,
        preview = preview,
        lifecycleOwner = lifecycleOwner,
        profile = profile,
        artistType = artistType,
        sourceFilter = sourceFilter,
        includeDeviceGroups = includeDeviceGroups,
        sort = sort,
        search = search,
        itemsToFilterState = itemsToFilterState,
        itemsState = itemsState,
        itemsOnDisplayState = itemsOnDisplayState,
    )
    val displayedGrid = rememberHomeFilteredGrid("artists", lazyGridState, gridReady, itemsOnDisplay) { it.id }
    val loadingTransition = rememberShimmerTransition(displayedGrid == null)
    val (hasPlaybackTargets, hasPlaylistTargets, shuffle, smartShuffle, playNext, enqueue, addToPlaylist, exportDialog) =
        rememberHomeArtistTrackActions(
            context, preview, gridReady, groups, artistType, itemsOnDisplay, ::actionTargets,
            itemSelector, binder, menuState, navController,
        )


    SearchEmptyFeedback(
        query = search.filterQuery,
        empty = itemsOnDisplay.isEmpty(),
        loading = !gridReady
    )

    val sync = rememberHomeArtistImport(preview)

    val offlineMode by OfflineMode.rememberEnabled()

    val attemptedCovers = remember(profile) { HashSet<String>() }
    val coverConcurrency = remember { Semaphore(3) }
    val observeListening = preview == null &&
        (sort.sortBy == ArtistSortBy.PlayCount || sort.sortBy == ArtistSortBy.ListeningTime)
    val listeningTotals by remember(observeListening, profile, artistType) {
        if (!observeListening) flowOf(emptyMap())
        else {
            val totals = if (artistType == ArtistsType.History) Database.artistTable.historyListeningTotals()
                else Database.eventTable.getArtistListeningTotals()
            totals.map { rows -> rows.associateBy { it.artistId } }
        }
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)



    val floatingBackdrop = rememberGlassFloatingActionBackdrop()

    DeviceLibraryPullRefresh(includeDeviceGroups) {
        Box (
            modifier = Modifier
                .background(colorPalette().background0)
                .fillMaxHeight()
                .fillMaxWidth()
        ) {

            Column( Modifier.fillMaxSize() ) {

                val toolbarTab = when (artistType) {
                    ArtistsType.OnDevice -> "dev"
                    ArtistsType.Favorites -> "favs"
                    ArtistsType.Disliked -> "disliked"
                    ArtistsType.History -> "history"
                    else -> "all"
                }
                val toolbarOrder = HomeArtistsToolbarSettingsDialog.portableLists().getValue(toolbarTab).visibleHomeToolbarIds()
                val playlistAnchor = playlistActionsAnchor(toolbarOrder)
                val playlistActions = rememberCollectionAddAction(
                    sourceId = "home-artists",
                    menuState = menuState,
                    canImportCollection = false,
                    hasTracks = "add_to_playlist" in toolbarOrder && gridReady && hasPlaylistTargets,
                    supportsAdd = "add_to_playlist" in toolbarOrder,
                    supportsExport = "export_dialog" in toolbarOrder && artistType != ArtistsType.OnDevice,
                    importFromCurrentCollection = false,
                    canExport = "export_dialog" in toolbarOrder && (gridReady && artistType != ArtistsType.OnDevice && hasPlaylistTargets),
                    openImport = {},
                    openPicker = addToPlaylist::openPicker,
                    openExport = exportDialog::onShortClick,
                )

                val toolbarButtons = buildList<Button> {
                    toolbarOrder.forEach { id ->
                        when(id) {
                            "sort" -> add(sort)
                            "position_lock" -> { if (sort.sortBy == ArtistSortBy.Custom) add(positionLock) }
                            "sync" -> { if (isYouTubeSyncEnabled() && !offlineMode) add(sync) }
                            "search" -> add(search)
                            "randomizer" -> add(randomizer)
                            "shuffle" -> add(itemSelector.guard(shuffle, hasPlaybackTargets))
                            "smart_shuffle" -> add(smartShuffle.action)
                            "item_selector" -> add(itemSelector.guard(itemSelector) { itemSelector.isActive || (gridReady && itemsOnDisplay.isNotEmpty()) })
                            "play_next" -> add(itemSelector.guard(playNext, hasPlaybackTargets))
                            "enqueue" -> add(itemSelector.guard(enqueue, hasPlaybackTargets))
                            playlistAnchor -> add(playlistActions)
                            "item_size" -> add(itemSize)
                        }
                    }
                }


                val hapticFeedback = LocalHapticFeedback.current

                val reorderableLazyGridState = rememberReorderableLazyGridState(
                    lazyGridState = lazyGridState
                ) { from, to ->
                    val mutableItems = itemsOnDisplay.toMutableList()
                    val fromIndex = mutableItems.indexOfFirst { it.id == from.key }
                    val toIndex = mutableItems.indexOfFirst { it.id == to.key }

                    if (fromIndex != -1 && toIndex != -1) {
                        val movedItem = mutableItems.removeAt(fromIndex)
                        mutableItems.add(toIndex, movedItem)
                        itemsOnDisplay = mutableItems
                    }
                }

                val header: @Composable (MutableFloatState, MutableIntState) -> Unit = { titleOffsetState, titleHeightState ->
                    HomeArtistsHeader(
                        titleOffsetState = titleOffsetState,
                        titleHeightState = titleHeightState,
                        search = search,
                        artistCount = { items.size },
                        toolbarButtons = toolbarButtons,
                        smartShuffle = smartShuffle,
                        chips = buttonsList,
                        artistType = artistType,
                        onArtistTypeChanged = { artistType = it },
                        showOriginFilter = artistType != ArtistsType.OnDevice && showYouTubeOrigin,
                        filterBy = { filterBy },
                        onFilterChanged = { filterBy = it },
                        menuState = menuState,
                        exportDialog = { exportDialog.Render() },
                    )
                }

        Box(modifier = Modifier.fillMaxSize().glassFloatingActionContent(floatingBackdrop)) {


                    val headerHeightState = remember { androidx.compose.runtime.mutableIntStateOf(0) }
                    val headerHeight by headerHeightState
                    val headerOffset by headerOffsetState

                    val nestedScrollConnection = rememberHomeHeaderConnection(headerHeight, headerOffsetState, itemsOnDisplay.isNotEmpty(), scrollState = lazyGridState)

                    HomeChromeLayout(
                        modifier = Modifier.fillMaxSize().nestedScroll(nestedScrollConnection),
                        header = {
                            HomeCollapsingHeader(
                                headerOffset = headerOffsetState,
                                headerHeight = headerHeightState,
                                topContentInset = topContentInsetProvider,
                            ) { header(headerOffsetState, headerHeightState) }
                        },
                    ) {
                        val headerDensity = androidx.compose.ui.platform.LocalDensity.current
                        val gridPadding = rememberPageChromeContentPadding(
                            topInsetProvider = scrollContentInsetProvider,
                            base = PaddingValues(bottom = Dimensions.bottomSpacer),
                            extraTopProvider = { with(headerDensity) { headerHeight.toDp() } },
                        )
                        LazyVerticalGrid(
                            state = lazyGridState,
                            columns = GridCells.Adaptive( itemSize.size.dp ),
                            modifier = Modifier.then(loadingTransition.contentModifier()).background( colorPalette().background0 ).fillMaxSize(),
                            contentPadding = gridPadding
                        ) {
                            homeArtistGridItems(
                                displayedGrid = displayedGrid,
                                itemSize = itemSize,
                                forceShimmer = forceShimmer,
                                repairCover = { artist ->
                                    HomeArtistCoverRepair(
                                        artist, preview == null, offlineMode, attemptedCovers,
                                        coverConcurrency, coroutineScope,
                                    )
                                },
                                reorderableLazyGridState = reorderableLazyGridState,
                                gridReady = gridReady,
                                canReorder = {
                                    gridReady && !positionLock.isLocked() &&
                                        sort.sortBy == ArtistSortBy.Custom && sort.sortOrder == SortOrder.Ascending
                                },
                                hapticFeedback = hapticFeedback,
                                onReorderFinished = {
                                    val currentItems = itemsOnDisplay.toList()
                                    Database.asyncTransaction {
                                        currentItems.forEachIndexed { index, artist ->
                                            artistTable.updatePosition(artist.id, index)
                                        }
                                    }
                                },
                                itemSelector = itemSelector,
                                disableScrollingText = { disableScrollingText },
                                sortBy = { sort.sortBy },
                                listeningTotal = { listeningTotals[it] },
                                typography = typography,
                                showYouTubeOrigin = { showYouTubeOrigin },
                                onOpenArtist = { artist ->
                                    search.hideIfEmpty()
                                    onArtistClick(artist)
                                },
                                onLongClick = { artist ->
                                    menuState.display {
                                        LocalArtistItemMenu(navController = navController, artist = artist).MenuComponent()
                                    }
                                },
                            )
                        }
                        loadingTransition.Placeholder {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(itemSize.size.dp),
                                contentPadding = gridPadding,
                                userScrollEnabled = false,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(HomePlaceholderCount, key = { "loading_artist_$it" }, contentType = { "loading" }) {
                                    ArtistItemPlaceholder(itemSize.size.dp, alternative = true)
                                }
                            }
                        }

                HomeArtistEmptyGrid(
                    showEmptyGrid = gridReady && displayedGrid?.isEmpty() == true,
                    scrollContentInsetProvider = scrollContentInsetProvider,
                    headerOffsetPx = { headerHeight + headerOffset },
                    isFilterBlank = { search.filterQuery.isBlank() },
                )
                    }
            }
            }

            HomeGridFloatingActions(
                floatingBackdrop = floatingBackdrop,
                lazyGridState = lazyGridState,
                onSearchClick = onSearchClick,
                onSettingsClick = onSettingsClick,
            )
        }
    }
}
