@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.home.screen.album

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
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import sh.calvin.reorderable.rememberReorderableLazyGridState
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.backup.exporting.dialog.ExportSongsToCSVDialog
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsSettingsDialog
import app.n_zik.android.design.glass.actions.GlassFloatingActions
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.feature.library.albums.menu.AlbumItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.chrome.sideAwareLandscapeBarsToggleButton
import app.n_zik.android.app.navigation.floating.FloatingActionSiblingSpace
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.app.navigation.tabs.toolbar.Randomizer
import app.n_zik.android.design.collection.rememberCollectionSmartShuffle
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.feature.home.screen.grid.rememberHomeFilteredGrid
import app.n_zik.android.feature.home.screen.header.HomeCollapsingHeader
import app.n_zik.android.feature.home.screen.header.rememberHomeHeaderConnection
import app.n_zik.android.feature.home.screen.ondevice.DeviceLibraryPullRefresh
import app.n_zik.android.feature.home.screen.HomeChromeLayout
import app.n_zik.android.feature.home.screen.HomePlaceholderCount
import app.n_zik.android.feature.home.screen.queueHomeCollection
import app.n_zik.android.design.state.persist.persistList
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.ondevice.deviceLibraryEnabled
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.options.AlbumsType
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.feature.library.playlists.components.PositionLock
import app.n_zik.android.design.menu.actions.Enqueue
import app.n_zik.android.app.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.app.navigation.floating.MultiFloatingActionsContainer
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.settings.Preference.HOME_ALBUM_ITEM_SIZE
import app.n_zik.android.data.settings.albumTypeKey
import app.n_zik.android.data.sync.autoSyncToolbutton
import app.n_zik.android.data.settings.autosyncAlbumsKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.filterByKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.homeAlbumsOrderKey
import app.n_zik.android.data.sync.importYTMLikedAlbums
import app.n_zik.android.playback.controls.addNextOffMain
import app.n_zik.android.playback.controls.enqueueOffMain
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showFavoritesAlbumKey
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.android.data.settings.showHistoryAlbumsKey
import app.n_zik.android.data.settings.showOnDeviceAlbumsKey

@OptIn(ExperimentalMaterial3Api::class)
@ExperimentalTextApi
@UnstableApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun HomeAlbums(
    navController: NavController,
    onAlbumClick: (Album) -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    topContentInsetProvider: () -> Dp = { 0.dp },
    scrollContentInsetProvider: () -> Dp = topContentInsetProvider,
) {
    val menuState = LocalMenuState.current
    val binder = LocalPlayerServiceBinder.current

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    var albumType by rememberPreference(albumTypeKey, AlbumsType.Library )
    val lazyGridState = rememberLazyGridState()
    val headerOffsetState = rememberSaveable { androidx.compose.runtime.mutableFloatStateOf(0f) }

    val itemsState = key(albumType) { persistList<Album>( "home/albums/$albumType/items" ) }
    val items by itemsState
    val itemsToFilterState = key(albumType) { persistList<Album>( "home/albums/$albumType/itemsToFilter" ) }
    var filterBy by rememberPreference(filterByKey, FilterBy.All)
    val (colorPalette, typography) = LocalAppearance.current

    val itemsOnDisplayState = key(albumType) { persistList<Album>( "home/albums/$albumType/on_display" ) }
    var itemsOnDisplay by itemsOnDisplayState

    val search = Search.forHome()
    val itemSelector = ItemSelector<Album>()

    val sort = homeAlbumSort(albumType)
    val positionLock = remember( sort.sortOrder ) { PositionLock(sort.sortOrder) }

    val itemSize = ItemSize.init( HOME_ALBUM_ITEM_SIZE )

    fun actionTargets() = itemSelector.actionTargets(itemsOnDisplay, Album::id, Album::id, selectionOrder = true)
    val randomizer = object: Randomizer<Album> {
        override fun getItems(): List<Album> = actionTargets()
        override fun onClick(index: Int) {
            getItems().getOrNull(index)?.let(onAlbumClick)
        }
    }

    val scope = rememberCoroutineScope()
    val showOnDeviceTab by rememberPreference(showOnDeviceAlbumsKey, true)
    val deviceLibraryAvailable = deviceLibraryEnabled()
    val showOnDevice = deviceLibraryAvailable && showOnDeviceTab
    val onDeviceLabel = stringResource(R.string.library_on_device_title)
    val showFavoritesAlbum by rememberPreference(showFavoritesAlbumKey, true)
    val showDislikedAlbum by rememberPreference(excludeDislikedAlbumsKey, DislikeMode.Enabled)
    val homeAlbumsOrderPref by rememberPreference(homeAlbumsOrderKey, "")

    val showHistory by rememberPreference(showHistoryAlbumsKey, true)
    val order = remember(homeAlbumsOrderPref) { HomeAlbumsSettingsDialog.parseOrder(homeAlbumsOrderPref) }
    val chips = mapOf(
        "all" to (AlbumsType.Library to stringResource(R.string.common_option_all)),
        "favorites" to (AlbumsType.Favorites to stringResource(R.string.library_favorites_title)).takeIf { showFavoritesAlbum },
        "disliked" to (AlbumsType.Disliked to stringResource(R.string.library_disliked_title)).takeIf { showDislikedAlbum.isEnabled },
        "on_device" to (AlbumsType.OnDevice to onDeviceLabel).takeIf { showOnDevice },
        "history" to (AlbumsType.History to stringResource(R.string.library_history_title)).takeIf { showHistory },
    )
    val buttonsList = order.mapNotNull(chips::get)

    LaunchedEffect(buttonsList, albumType) {
        if (buttonsList.none { it.first == albumType }) albumType = AlbumsType.Library
    }

    val showOriginFilter = albumType != AlbumsType.OnDevice && isYouTubeSyncEnabled()
    val sourceFilter = if (showOriginFilter) filterBy else FilterBy.All
    val includeDeviceGroups = deviceLibraryAvailable && sourceFilter != FilterBy.YoutubeLibrary

    val context = LocalContext.current
    val preview = LocalThemePreview.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val profile = getActiveProfile(context)
    val (groups, gridReady, forceShimmer) = observeHomeAlbums(
        context = context,
        preview = preview,
        lifecycleOwner = lifecycleOwner,
        profile = profile,
        albumType = albumType,
        sourceFilter = sourceFilter,
        includeDeviceGroups = includeDeviceGroups,
        sort = sort,
        search = search,
        itemsToFilterState = itemsToFilterState,
        itemsState = itemsState,
        itemsOnDisplayState = itemsOnDisplayState,
    )
    val displayedGrid = rememberHomeFilteredGrid("albums", lazyGridState, gridReady, itemsOnDisplay) { it.id }
    val loadingTransition = rememberShimmerTransition(displayedGrid == null)
    val (hasTrackTargets, action, captureMediaItems, collectionIdsWithTracks) = rememberHomeAlbumTrackActions(
        context, preview, gridReady, groups,
        actionTargets = { itemSelector.actionTargets(itemsOnDisplay, Album::id, Album::id, selectionOrder = true) },
        selectionActive = { itemSelector.isActive },
    )
    val hasPlaybackTargets = { gridReady && preview == null && binder != null && hasTrackTargets() }
    val smartShuffle = rememberCollectionSmartShuffle(
        key = itemsOnDisplay,
        enabled = gridReady && albumType != AlbumsType.OnDevice && preview == null &&
            itemsOnDisplay.any { !isDeviceAlbumId(it.id) && it.id in collectionIdsWithTracks },
        actionEnabled = !itemSelector.isActive && binder != null,
        loadSource = { action.snapshot()?.invoke().orEmpty().map { it.first } },
    )
    val shuffle = SongShuffler.deferredMediaItems {
        val includeRecommendations = !itemSelector.isActive
        val load = captureMediaItems()
        load?.let { suspend { it()?.let { tracks -> if (includeRecommendations) smartShuffle.mix(tracks) else tracks } } }
    }
    fun queueSelection(playNext: Boolean) {
        val player = binder?.player ?: return
        val load = captureMediaItems() ?: return
        val endSelection = itemSelector.captureSelectionCompletion()
        val menuKey = menuState.transitionKey
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            val queued = queueHomeCollection(load) { items ->
                if (playNext) player.addNextOffMain(items, context)
                else player.enqueueOffMain(items, context)
            }
            if (queued) {
                endSelection()
                if (menuState.isCurrentMenu(menuKey)) menuState.hide()
            }
        }
    }

    val playNext = PlayNext(dismissOnClick = false) { queueSelection(playNext = true) }
    val enqueue = Enqueue(dismissOnClick = false) { queueSelection(playNext = false) }
    val addToPlaylist = PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = captureMediaItems,
        onFailure = { error, preview ->
            Timber.tag("HomeAlbum").e(error, "Failed to add songs to playlist ${preview.playlist.name}")
        },
        itemSelector = itemSelector,
        localDestinationsOnly = actionTargets().any { isDeviceAlbumId(it.id) },
    )
    val exportDialog = ExportSongsToCSVDialog.deferred(
        "Albums",
        { action.snapshot()?.let { load -> suspend { load()?.map { it.first } } } },
        selectionActive = { itemSelector.isActive },
    )
    val hasPlaylistTargets = hasTrackTargets()

    SearchEmptyFeedback(
        query = search.filterQuery,
        empty = itemsOnDisplay.isEmpty(),
        loading = !gridReady
    )

    val sync = autoSyncToolbutton(R.string.sync_albums, autosyncAlbumsKey) { scope.launch { importYTMLikedAlbums(force = true) } }

    val offlineMode by OfflineMode.rememberEnabled()

    val attemptedCovers = remember(profile) { HashSet<String>() }
    val observeListening = preview == null &&
        (sort.sortBy == AlbumSortBy.PlayCount || sort.sortBy == AlbumSortBy.ListeningTime)
    val listeningTotals by remember(observeListening, profile, albumType) {
        if (!observeListening) flowOf(emptyMap())
        else {
            val totals = if (albumType == AlbumsType.History) Database.albumTable.historyListeningTotals()
                else Database.eventTable.getAlbumListeningTotals()
            totals.map { rows -> rows.associateBy { it.albumId } }
        }
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    val doAutoSync by rememberPreference(autosyncAlbumsKey, false)
    var justSynced by rememberSaveable { mutableStateOf(!doAutoSync) }

    LaunchedEffect(justSynced, doAutoSync) {
        if (preview == null && !justSynced && importYTMLikedAlbums())
            justSynced = true
    }

    val floatingBackdrop = rememberGlassFloatingActionBackdrop()

    DeviceLibraryPullRefresh(includeDeviceGroups) {
        Box(
            modifier = Modifier
                .background(colorPalette().background0)
                .fillMaxHeight()
                .fillMaxWidth()
        ) {

            Column( Modifier.fillMaxSize() ) {

                val toolbarButtons = homeAlbumToolbarButtons(
                    albumType = albumType,
                    menuState = menuState,
                    itemSelector = itemSelector,
                    gridReady = gridReady,
                    hasPlaylistTargets = hasPlaylistTargets,
                    hasVisibleRows = { itemsOnDisplay.isNotEmpty() },
                    hasPlaybackTargets = hasPlaybackTargets,
                    showSync = isYouTubeSyncEnabled() && !offlineMode,
                    sort = sort,
                    positionLock = positionLock.takeIf { sort.sortBy == AlbumSortBy.Custom },
                    sync = sync,
                    search = search,
                    randomizer = randomizer,
                    shuffle = shuffle,
                    smartShuffle = smartShuffle.action,
                    playNext = playNext,
                    enqueue = enqueue,
                    itemSize = itemSize,
                    openPicker = addToPlaylist::openPicker,
                    openExport = exportDialog::onShortClick,
                )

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
                    HomeAlbumsHeader(
                        titleOffsetState = titleOffsetState,
                        titleHeightState = titleHeightState,
                        search = search,
                        albumCount = { items.size },
                        toolbarButtons = toolbarButtons,
                        smartShuffle = smartShuffle,
                        chips = buttonsList,
                        albumType = albumType,
                        onAlbumTypeChanged = { albumType = it },
                        showOriginFilter = showOriginFilter,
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
                            contentPadding = gridPadding,
                            modifier = Modifier.then(loadingTransition.contentModifier()).background( colorPalette().background0 ).fillMaxSize()
                        ) {
                            homeAlbumGridItems(
                                displayedGrid = displayedGrid,
                                itemSize = itemSize,
                                forceShimmer = forceShimmer,
                                repairMissingCovers = preview == null,
                                attemptedCovers = attemptedCovers,
                                reorderableLazyGridState = reorderableLazyGridState,
                                gridReady = gridReady,
                                canReorder = {
                                    gridReady && !positionLock.isLocked() &&
                                        sort.sortBy == AlbumSortBy.Custom && sort.sortOrder == SortOrder.Ascending
                                },
                                hapticFeedback = hapticFeedback,
                                onReorderFinished = {
                                    val currentItems = itemsOnDisplay.toList()
                                    Database.asyncTransaction {
                                        currentItems.forEachIndexed { index, album ->
                                            albumTable.updatePosition(album.id, index)
                                        }
                                    }
                                },
                                itemSelector = itemSelector,
                                disableScrollingText = { disableScrollingText },
                                sortBy = { sort.sortBy },
                                listeningTotal = { listeningTotals[it] },
                                typography = typography,
                                onOpenAlbum = { album ->
                                    search.hideIfEmpty()
                                    onAlbumClick(album)
                                },
                                onLongClick = { album ->
                                    menuState.display {
                                        AlbumItemMenu(
                                            navController = navController,
                                            album = album,
                                            binder = binder,
                                        ).MenuComponent()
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
                                items(HomePlaceholderCount, key = { "loading_album_$it" }, contentType = { "loading" }) {
                                    HomeAlbumGridPlaceholder(itemSize.size.dp)
                                }
                            }
                        }

                if (gridReady && displayedGrid?.isEmpty() == true) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(rememberPageChromeContentPadding(topInsetProvider = scrollContentInsetProvider, base = PaddingValues(top = with(androidx.compose.ui.platform.LocalDensity.current) { (headerHeight + headerOffset).coerceAtLeast(0f).toDp() }, bottom = Dimensions.bottomSpacer))),
                        contentAlignment = Alignment.Center
                    ) {
                        if (search.filterQuery.isBlank()) SearchNoResults(text = stringResource(R.string.common_empty_items))
                    }
                }
                    }
            }
            }

            GlassFloatingActions(floatingBackdrop) {
                val showFloatingIcon by rememberPreference(showFloatingIconKey, false)
                val barsToggle = sideAwareLandscapeBarsToggleButton()
                FloatingActionsContainerWithScrollToTop(
                    reservedEndSpace = if (showFloatingIcon) FloatingActionSiblingSpace else 0.dp,
                    lazyGridState = lazyGridState,
                    iconId = barsToggle?.iconId,
                    onClick = barsToggle?.onClick
                )

                if ( showFloatingIcon )
                    MultiFloatingActionsContainer(
                        iconId = R.drawable.search,
                        onClick = onSearchClick,
                        onClickSettings = onSettingsClick,
                        onClickSearch = onSearchClick
                    )
            }
        }
    }
}
