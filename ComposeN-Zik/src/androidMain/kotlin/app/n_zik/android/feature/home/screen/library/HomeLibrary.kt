@file:JvmName("HomeLibraryKt")
@file:JvmMultifileClass

@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.home.screen.library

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
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import sh.calvin.reorderable.rememberReorderableLazyGridState
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.playlists.dialog.NewPlaylistDialog
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.feature.library.playlists.menu.import.LocalLibraryPlaylistImport
import app.n_zik.android.feature.library.playlists.menu.local.LocalPlaylistItemMenu
import app.n_zik.android.feature.library.playlists.menu.import.rememberLibraryPlaylistImportMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.feature.home.screen.grid.HomeGridFloatingActions
import app.n_zik.android.feature.home.screen.grid.rememberHomeFilteredGrid
import app.n_zik.android.feature.home.screen.header.HomeCollapsingHeader
import app.n_zik.android.feature.home.screen.header.rememberHomeHeaderConnection
import app.n_zik.android.feature.home.screen.ondevice.DeviceLibraryPullRefresh
import app.n_zik.android.feature.home.screen.HomeChromeLayout
import app.n_zik.android.feature.home.screen.HomePlaceholderCount
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.isYouTubePlaylistSource
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.ondevice.deviceLibraryEnabled
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.rewind.data.RewindPlaylists.rewindDisplayName
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.feature.library.options.PlaylistsType
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.feature.library.playlists.components.PositionLock
import app.n_zik.android.design.items.PlaylistItemPlaceholder
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.Preference.HOME_LIBRARY_ITEM_SIZE
import app.n_zik.android.data.sync.autoSyncToolbutton
import app.n_zik.android.data.settings.autosyncPlaylistsKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.homePlaylistsOrderKey
import app.n_zik.android.data.sync.importYTMLibrarySongs
import app.n_zik.android.data.sync.importYTMPlaylists
import app.n_zik.android.data.sync.importYTMUploadedAlbums
import app.n_zik.android.data.sync.importYTMUploadedSongs
import app.n_zik.android.data.settings.playlistTypeKey
import app.n_zik.android.data.settings.rememberDataStoreBooleanPreference
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showHistoryPlaylistsKey
import app.n_zik.android.data.settings.showMonthlyPlaylistsKey
import app.n_zik.android.data.settings.showOnDevicePlaylistsKey
import app.n_zik.android.data.settings.showPinnedPlaylistsKey
import app.n_zik.android.data.settings.showYtPlaylistsKey

@ExperimentalMaterial3Api
@UnstableApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun HomeLibrary(
    navController: NavController,
    onPlaylistClick: (Playlist) -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    topContentInsetProvider: () -> Dp = { 0.dp },
    scrollContentInsetProvider: () -> Dp = topContentInsetProvider,
) {
    val menuState = LocalMenuState.current
    val binder = LocalPlayerServiceBinder.current

    var playlistType by rememberPreference(playlistTypeKey, PlaylistsType.Playlist)
    val lazyGridState = rememberLazyGridState()
    val headerOffsetState = rememberSaveable { mutableFloatStateOf(0f) }
    var youtubeLibraryFilter by rememberPreference(YOUTUBE_LIBRARY_FILTER_KEY, YouTubeLibraryFilter.All)
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    // Full offline mode (spec-full-offline-mode): network toolbar actions removed;
    // the import dialog prunes its network choices.
    val offlineMode by OfflineMode.rememberEnabled()

    val context = LocalContext.current
    val previewSession = LocalThemePreview.current
    val search = Search.forHome()
    val itemSelector = ItemSelector<PlaylistPreview>()
    val showHistoryPlaylists by rememberPreference(showHistoryPlaylistsKey, true)
    val showPinnedPlaylists by rememberPreference(showPinnedPlaylistsKey, true)
    val showRewindPlaylists by rememberPreference(showMonthlyPlaylistsKey, true)
    val rewindEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_ENABLED, true)
    val showRewind = rewindEnabled && showRewindPlaylists
    val showOnDeviceTab by rememberPreference(showOnDevicePlaylistsKey, true)
    val deviceLibraryAvailable = deviceLibraryEnabled()
    val showOnDevice = deviceLibraryAvailable && showOnDeviceTab
    val showYtPlaylists by rememberPreference(showYtPlaylistsKey, true)
    val rewindMonthlyPlaylistEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true)
    val rewindYearlyPlaylistEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)
    var rewindPlaylistsFilter by rememberPreference(RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY, RewindPlaylists.Filter.All)
    val libraryScope = HomeLibraryPlaylistScope(
        playlistType, youtubeLibraryFilter, search.filterQuery,
        rewindEnabled && rewindMonthlyPlaylistEnabled, rewindEnabled && rewindYearlyPlaylistEnabled, rewindPlaylistsFilter,
        rewindEnabled = rewindEnabled,
    )
    LaunchedEffect(libraryScope) { itemSelector.isActive = false }

    val sort = rememberHomeLibrarySort(playlistType, deviceLibraryAvailable)
    val positionLock = remember( sort.sortOrder ) { PositionLock(sort.sortOrder) }
    fun canReorderPlaylists() =
        canReorderHomePlaylists(search.filterQuery, sort.sortBy, sort.sortOrder, positionLock.isLocked())
    val itemSize = ItemSize.init( HOME_LIBRARY_ITEM_SIZE )

    val importMenu = LocalLibraryPlaylistImport.current ?: rememberLibraryPlaylistImportMenu(offlineMode)
    val coroutineScope = rememberCoroutineScope()
    val sync = autoSyncToolbutton(R.string.sync_imported_playlists_automatic_title, autosyncPlaylistsKey) {
        coroutineScope.launch {
            runHomeLibrarySync {
                importYTMPlaylists(force = true)
                importYTMLibrarySongs(force = true)
                importYTMUploadedSongs(force = true)
                importYTMUploadedAlbums(force = true)
            }
        }
    }

    val forceShimmer = forceLoadingShimmerPreview()
    fun playlistDisplayName(name: String) = context.rewindDisplayName(cleanPrefix(name))
    val playlistObservation = observeHomeLibraryPlaylists(
        context, previewSession, libraryScope, showOnDevice, sort, ::playlistDisplayName,
    )
    var itemsOnDisplay by playlistObservation.itemsOnDisplay
    val rows by playlistObservation.rows
    val filteredItems = remember(rows) { rows.storedPreviews() }
    val devicePlaylistIds by playlistObservation.devicePlaylistIds
    val playlistIdsWithDeviceTracks by playlistObservation.playlistIdsWithDeviceTracks
    val gridReady = playlistObservation.gridReady
    val displayedGrid = rememberHomeFilteredGrid("playlists", lazyGridState, gridReady, rows) { it.key }
    val loadingTransition = rememberShimmerTransition(displayedGrid == null)
    fun actionTargets() = if (gridReady) {
        homeLibraryActionTargets(filteredItems, itemSelector, itemSelector.isActive)
    } else emptyList()
    val hasEligibleSelection = { actionTargets().isNotEmpty() }
    val pendingDeletion = remember { mutableStateOf<HomeLibraryPlaylistDeletion?>(null) }
    val deletePlaylistsButton = homeLibraryPlaylistDeletionAction(context, itemSelector, ::actionTargets, pendingDeletion)
    val (shuffle, smartShuffle, playNext, enqueue, addToPlaylist, exportDialog) =
        rememberHomeLibraryTrackActions(
            context, previewSession, gridReady, playlistType, filteredItems, playlistIdsWithDeviceTracks,
            ::actionTargets, itemSelector, binder, menuState, navController,
            browsingRestoreScope = {
                boundProcessStorageIdentity()?.takeIf {
                    previewSession == null && !itemSelector.isActive && playlistType != PlaylistsType.OnDevice &&
                        ProfileWorkOwner.isBound(context, it)
                }?.let { owner ->
                    listOf(
                        owner.id, owner.generation, playlistType.name,
                        youtubeLibraryFilter.name.takeIf { playlistType == PlaylistsType.YTPlaylist }.orEmpty(),
                        rewindPlaylistsFilter.name.takeIf { playlistType == PlaylistsType.MonthlyPlaylist }.orEmpty(),
                        sort.sortBy.name, sort.sortOrder.name, search.filterQuery,
                    ).joinToString("\u0000")
                }
            },
        )

    val observeListening = previewSession == null &&
        (sort.sortBy == PlaylistSortBy.PlayCount || sort.sortBy == PlaylistSortBy.ListeningTime)
    val listeningTotals by remember(observeListening) {
        if (observeListening) Database.eventTable.getPlaylistListeningTotals()
            .map { rows -> rows.associateBy { it.playlistId } }
        else flowOf(emptyMap())
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    val homePlaylistsOrderPref by rememberPreference(homePlaylistsOrderKey, "")

    val buttonsList = rememberHomeLibraryPlaylistChips(
        homePlaylistsOrderPref = homePlaylistsOrderPref,
        showOnDevice = showOnDevice,
        showYtPlaylists = showYtPlaylists,
        showHistoryPlaylists = showHistoryPlaylists,
        showPinnedPlaylists = showPinnedPlaylists,
        showRewind = showRewind,
    )

    LaunchedEffect(buttonsList, playlistType) {
        if (buttonsList.none { it.first == playlistType }) playlistType = PlaylistsType.Playlist
    }

    val doAutoSync by rememberPreference(autosyncPlaylistsKey, false)
    var justSynced by rememberSaveable { mutableStateOf(!doAutoSync) }

    LaunchedEffect(justSynced, doAutoSync) {
        if (previewSession == null && !justSynced) {
            justSynced = runHomeLibrarySync { importYTMPlaylists() }
        }
    }

    val (refreshing, refreshPodcasts) = rememberHomeLibraryPodcastRefresh {
        if (gridReady) homeLibraryActionTargets(filteredItems, itemSelector, itemSelector.isActive) else emptyList()
    }

    val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(context)
    val floatingBackdrop = rememberGlassFloatingActionBackdrop()
    val createFromDeviceTab = playlistType == PlaylistsType.OnDevice
    val createPlaylist = NewPlaylistDialog(
        localOnly = createFromDeviceTab,
        onPlaylistCreated = onPlaylistClick.takeIf { createFromDeviceTab },
    )

    DeviceLibraryPullRefresh(playlistType == PlaylistsType.OnDevice, isOnline, refreshing, refreshPodcasts) {
        Box(
            modifier = Modifier
                .background(colorPalette().background0)
                .fillMaxHeight()
                .fillMaxWidth()
        ) {

            Column( Modifier.fillMaxSize() ) {

                val toolbarButtons = homeLibraryToolbarButtons(
                    playlistType = playlistType,
                    youtubeLibraryFilter = youtubeLibraryFilter,
                    menuState = menuState,
                    itemSelector = itemSelector,
                    hasTracksToAdd = actionTargets().any { it.songCount > 0 },
                    hasVisibleRows = { filteredItems.isNotEmpty() },
                    hasEligibleSelection = hasEligibleSelection,
                    hasPlayer = binder != null,
                    showSync = isYouTubeSyncEnabled() && !offlineMode,
                    sort = sort,
                    positionLock = positionLock.takeIf { sort.sortBy == PlaylistSortBy.Custom },
                    sync = sync,
                    search = search,
                    shuffle = shuffle,
                    smartShuffle = smartShuffle.action,
                    playNext = playNext,
                    enqueue = enqueue,
                    deletePlaylistsButton = deletePlaylistsButton,
                    itemSize = itemSize,
                    openExport = exportDialog::onShortClick,
                    importDialogOpen = importMenu.isOpen,
                    openImport = importMenu::open,
                    openPicker = addToPlaylist::openPicker,
                    openCreate = createPlaylist::onShortClick,
                )

                SearchEmptyFeedback(
                    query = search.filterQuery,
                    empty = rows.isEmpty(),
                    loading = !gridReady
                )

                val hapticFeedback = LocalHapticFeedback.current
                val reorderableLazyGridState = rememberReorderableLazyGridState(
                    lazyGridState = lazyGridState
                ) { from, to ->
                    if (!canReorderPlaylists()) return@rememberReorderableLazyGridState
                    val mutableItemsOnDisplay = itemsOnDisplay.toMutableList()
                    val fromIndex = mutableItemsOnDisplay.indexOfFirst { it.playlist.id == from.key }
                    val toIndex = mutableItemsOnDisplay.indexOfFirst { it.playlist.id == to.key }

                    if (fromIndex != -1 && toIndex != -1) {
                        val movedItem = mutableItemsOnDisplay.removeAt(fromIndex)
                        mutableItemsOnDisplay.add(toIndex, movedItem)
                        itemsOnDisplay = mutableItemsOnDisplay
                    }
                }

                val header: @Composable (MutableFloatState, MutableIntState) -> Unit = { titleOffsetState, titleHeightState ->
                    HomeLibraryHeader(
                        titleOffsetState = titleOffsetState,
                        titleHeightState = titleHeightState,
                        search = search,
                        displayedGrid = displayedGrid,
                        toolbarButtons = toolbarButtons,
                        smartShuffle = smartShuffle,
                        chips = buttonsList,
                        playlistType = playlistType,
                        onPlaylistTypeChanged = { playlistType = it },
                        subfilterKind = {
                            when {
                                playlistType == PlaylistsType.YTPlaylist -> HomeLibrarySubfilter.YouTube
                                showRewind && playlistType == PlaylistsType.MonthlyPlaylist &&
                                    RewindPlaylists.rowVisible(rewindMonthlyPlaylistEnabled, rewindYearlyPlaylistEnabled) ->
                                    HomeLibrarySubfilter.Rewind
                                else -> null
                            }
                        },
                        subfilterContent = { kind ->
                            when (kind) {
                                HomeLibrarySubfilter.YouTube -> YouTubeLibraryFilterChip(youtubeLibraryFilter) {
                                    youtubeLibraryFilter = it
                                }
                                HomeLibrarySubfilter.Rewind -> RewindLibraryFilterChip(rewindPlaylistsFilter) {
                                    rewindPlaylistsFilter = it
                                }
                            }
                        },
                        exportDialog = { exportDialog.Render() },
                        createPlaylist = { createPlaylist.Render() },
                        deletionConfirmation = {
                            HomeLibraryPlaylistDeletionConfirmation(menuState, pendingDeletion, context, itemSelector)
                        },
                    )
                }

            Box(modifier = Modifier.fillMaxSize().glassFloatingActionContent(floatingBackdrop)) {
                    val headerHeightState = remember { androidx.compose.runtime.mutableIntStateOf(0) }
                    val headerHeight by headerHeightState
                    val headerOffset by headerOffsetState

                    val nestedScrollConnection = rememberHomeHeaderConnection(
                        headerHeight, headerOffsetState, rows.isNotEmpty(), scrollState = lazyGridState,
                    )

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
                            modifier = Modifier.then(loadingTransition.contentModifier())
                                .background(colorPalette().background0)
                                .fillMaxSize(),
                            contentPadding = gridPadding
                        ) {
                            homeLibraryPlaylistGridItems(
                                displayedGrid = displayedGrid,
                                itemSize = itemSize,
                                forceShimmer = forceShimmer,
                                playlistDisplayName = ::playlistDisplayName,
                                reorderableLazyGridState = reorderableLazyGridState,
                                gridReady = gridReady,
                                canReorderPlaylists = ::canReorderPlaylists,
                                hapticFeedback = hapticFeedback,
                                onReorderFinished = {
                                    val currentItems = itemsOnDisplay.toList()
                                    Database.asyncTransaction {
                                        currentItems.forEachIndexed { index, preview ->
                                            playlistTable.updatePosition(preview.playlist.id, index)
                                        }
                                    }
                                },
                                itemSelector = itemSelector,
                                disableScrollingText = { disableScrollingText },
                                showDeviceBadge = { playlist ->
                                    playlist.id in devicePlaylistIds.orEmpty() &&
                                        !isYouTubePlaylistSource(playlist.browseId, playlist.isYoutubePlaylist)
                                },
                                sortBy = { sort.sortBy },
                                listeningTotal = { listeningTotals[it] },
                                onOpenOnline = { browseId ->
                                    search.hideIfEmpty()
                                    navController.navigate(onlinePlaylistRoute(browseId))
                                },
                                onOpenPlaylist = { playlist ->
                                    search.hideIfEmpty()
                                    if (playlistType == PlaylistsType.OnDevice) {
                                        navController.navigate("localPlaylist/${playlist.id}?onDevice=true")
                                    } else {
                                        onPlaylistClick(playlist)
                                    }
                                },
                                onLongClick = { preview ->
                                    menuState.display {
                                        LocalPlaylistItemMenu(
                                            navController = navController,
                                            playlistPreview = preview,
                                            onDevice = playlistType == PlaylistsType.OnDevice,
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
                                items(HomePlaceholderCount, key = { "loading_playlist_$it" }, contentType = { "loading" }) {
                                    PlaylistItemPlaceholder(itemSize.size.dp, alternative = true, showChannel = false)
                                }
                            }
                        }

                if (gridReady && displayedGrid?.isEmpty() == true) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(rememberPageChromeContentPadding(topInsetProvider = scrollContentInsetProvider, base = PaddingValues(top = with(androidx.compose.ui.platform.LocalDensity.current) { (headerHeight + headerOffset).coerceAtLeast(0f).toDp() }, bottom = Dimensions.bottomSpacer))),
                        contentAlignment = Alignment.Center
                    ) {
                        if (search.filterQuery.isBlank()) {
                            val message = if (playlistType == PlaylistsType.OnDevice)
                                R.string.library_on_device_no_local_playlists else R.string.common_empty_items
                            SearchNoResults(text = stringResource(message))
                        }
                    }
                }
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
