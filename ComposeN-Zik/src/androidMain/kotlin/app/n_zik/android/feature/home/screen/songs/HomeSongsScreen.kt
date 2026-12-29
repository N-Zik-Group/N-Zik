package app.n_zik.android.feature.home.screen.songs

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.tabs.collection.LikeComponent
import app.n_zik.android.app.navigation.tabs.collection.SmartTrash
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.app.navigation.tabs.controls.Locator
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.playback.SmartShuffle
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.app.navigation.tabs.playback.showSmartShuffleResult
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.matching.SongMatch
import app.n_zik.android.data.matching.SongMatchRequest
import app.n_zik.android.data.matching.SongMatchState
import app.n_zik.android.data.matching.SongMatchStatus
import app.n_zik.android.data.matching.openSongMatching
import app.n_zik.android.data.ondevice.deviceLibraryEnabled
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.builtInPlaylistKey
import app.n_zik.android.data.settings.filterByKey
import app.n_zik.android.data.settings.homeSongsAllSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsCachedSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsDislikedSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsDownloadedSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsFavoritesSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsOnDeviceSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsTopSortMenuOrderKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showHistoryPlaylistKey
import app.n_zik.android.data.settings.showOnDevicePlaylistKey
import app.n_zik.android.data.sync.isYouTubeSyncEnabled
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.glass.actions.GlassFloatingActions
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.design.menu.actions.Enqueue
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.theme.appearanceBackground
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.backup.exporting.dialog.ExportSongsToCSVDialog
import app.n_zik.android.feature.backup.exporting.dialog.rememberCacheExportUi
import app.n_zik.android.feature.home.screen.HomeChromeLayout
import app.n_zik.android.feature.home.screen.header.HomeCollapsingHeader
import app.n_zik.android.feature.home.screen.header.rememberHomeHeaderConnection
import app.n_zik.android.feature.home.screen.ondevice.DeviceLibraryPullRefresh
import app.n_zik.android.feature.home.screen.ondevice.OnDeviceSong
import app.n_zik.android.feature.home.screen.songs.overlays.HomeSongMatchingDialogs
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.feature.library.playlists.components.PositionLock
import app.n_zik.android.feature.library.playlists.dialog.ImportPlaylistFormatDialog
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.library.songs.components.PeriodSelector
import app.n_zik.android.feature.library.songs.dialog.update.UpdateSongDialog
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.dialog.home.HomeSongsSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsToolbarSettingsDialog
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.addNextOffMain
import app.n_zik.android.playback.controls.enqueueOffMain
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatched

@RequiresApi(Build.VERSION_CODES.O)
@UnstableApi
@ExperimentalMaterial3Api
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun HomeSongsScreen(navController: NavController, topContentInsetProvider: () -> Dp = { 0.dp }, scrollContentInsetProvider: () -> Dp = topContentInsetProvider) {
    val isThemePreview = LocalThemePreview.current != null
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val lazyGridState = rememberLazyGridState()
    val itemSize = ItemSize.init(Preference.HOME_SONGS_ITEM_SIZE, Preference.HOME_SONGS_DISPLAY)

    // Keep local actions available while offline.
    val offlineModeState = OfflineMode.rememberEnabled()
    val offlineMode by offlineModeState

    val (playlistState, filterState, showOriginFilter, sourceFilter, showOnDeviceChip, includeDeviceSongs) =
        rememberHomeSongFilters()
    var builtInPlaylist by playlistState
    var filterBy by filterState
    var isRecommendationEnabled by remember { mutableStateOf(false) }
    var reportRecommendationResult by remember(builtInPlaylist) { mutableStateOf(false) }
    val showRecommendations = isRecommendationEnabled && !offlineMode &&
        "smart_shuffle" in HomeSongsToolbarSettingsDialog.tabAvailableIds[builtInPlaylist].orEmpty()
    var isRecommendationsLoading by remember { mutableStateOf(false) }

    var hiddenMatchRequestId by remember { mutableStateOf<String?>(null) }
    val matchScopeKey = "home-songs:${builtInPlaylist.name}"
    var matchCandidates by remember(matchScopeKey) { mutableStateOf<List<Song>?>(null) }
    val songMatch = currentHomeSongMatch(matchScopeKey, isThemePreview)
    var songsRefreshKey by remember { mutableIntStateOf(0) }

    val itemsOnDisplayState = remember { mutableStateListOf<Song>() }
    val recommendationsOnDisplay = remember { mutableStateOf(emptySet<String>()) }

    val itemSelector = ItemSelector<Song>()
    fun visibleSongs() = visibleHomeSongSources(itemsOnDisplayState, builtInPlaylist, includeDeviceSongs)
    fun getSongs() = itemSelector.actionTargets(visibleSongs(), Song::id, Song::id, selectionOrder = true)
    fun getRemoteSongs() = getSongs().filterNot(Song::isLocal)
    val hasEligibleSelection = { getSongs().isNotEmpty() }

    val openMatch by rememberUpdatedState<() -> Unit> {
        openSongMatching(
            scopeKey = matchScopeKey,
            current = SongMatch.state.value,
            songs = ::getSongs,
            showProgress = { hiddenMatchRequestId = null },
            showCandidates = { matchCandidates = it },
        )
    }

    fun startMatch(songs: List<Song>) {
        if (!SongMatch.start(context, SongMatchRequest(scopeKey = matchScopeKey, songs = songs))) {
            Toaster.e(R.string.song_matching_failed_message)
        }
    }

    val search = Search.forHome()
    val locator = homeSongLocator(lazyGridState, ::visibleSongs) { builtInPlaylist }

    val exportDialog = ExportSongsToCSVDialog(
        playlistBrowseId = "",
        playlistName = builtInPlaylist.name,
        songs = ::getSongs,
        selectionActive = { itemSelector.isActive },
    )

    val cacheExport = rememberCacheExportUi(
        binder = binder,
        visibleSongs = ::visibleSongs,
        getTargets = ::getSongs,
        selectionActive = { itemSelector.isActive },
    )

    val importMenu = rememberHomeSongsImportMenu(builtInPlaylist) { offlineMode }

    val queueMenuState = LocalMenuState.current
    val runningMatch = songMatch?.takeIf { it.status == SongMatchStatus.Running }
    HomeSongMatchingDialogs(
        menuState = queueMenuState,
        matchCandidates = matchCandidates,
        songMatch = songMatch,
        runningMatch = runningMatch,
        hiddenMatchRequestId = hiddenMatchRequestId,
        matchScopeKey = matchScopeKey,
        offlineModeState = offlineModeState,
        onDismissCandidates = { matchCandidates = null },
        onHideProgress = { hiddenMatchRequestId = it },
        onResult = { songsRefreshKey++ },
        startMatch = ::startMatch,
    )

    val shuffle = SongShuffler.fromMediaItems {
        val source = builtInPlaylist
        val recommendationIds = recommendationsOnDisplay.value
        getSongs().filterNot(Song::isUnmatched)
            .map { it.homePlaybackItem(source, recommendationIds) }
    }
    val smartShuffle = SmartShuffle(
        isRecommendationEnabled = { isRecommendationEnabled },
        isRecommendationsLoading = { isRecommendationsLoading },
        isActionAvailable = { isRecommendationEnabled || visibleSongs().any { !it.isLocal && !it.isUnmatched } },
        onToggleRecommendation = {
            isRecommendationEnabled = !isRecommendationEnabled
            reportRecommendationResult = isRecommendationEnabled
        }
    )
    fun queueSelection(playNext: Boolean) {
        queueHomeSongs(
            binder, context, ::getSongs, itemSelector, queueMenuState, { builtInPlaylist }, recommendationsOnDisplay, playNext,
        )
    }

    val playNext = PlayNext(enabled = binder != null, dismissOnClick = false) { queueSelection(playNext = true) }
    val enqueue = Enqueue(enabled = binder != null, dismissOnClick = false) { queueSelection(playNext = false) }
    val addToFavorite = LikeComponent(::getSongs)
    val addToPlaylist = PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = {
            val songs = getSongs()
            if (itemSelector.isActive && songs.isEmpty()) null else suspend { songs.map(Song::asMediaItem) }
        },
        onFailure = { throwable, _ ->
            Timber.tag("HomeSongsScreen").e(throwable, "Failed to add songs to playlist")
        },
        itemSelector = itemSelector,
        localDestinationsOnly = getSongs().any(Song::isLocal),
    )

    val hasStreamingData by rememberHomeStreamingData(builtInPlaylist, isThemePreview, binder)

    val smartTrash = SmartTrash(
        builtInPlaylist = { builtInPlaylist },
        getSongs = ::getRemoteSongs,
        isSelectionActive = { itemSelector.isActive },
    )

    val sortMenuIds = HomeSongsSortSettingsDialog.tabAvailableIds.getValue(builtInPlaylist)
    val songSort = homeSongSort(builtInPlaylist, sortMenuIds)
    songSort.onDeviceCriterionAvailable = includeDeviceSongs
    val positionLock = remember( songSort.sortOrder ) { PositionLock(songSort.sortOrder) }
    val topPlaylists = PeriodSelector( Preference.HOME_SONGS_TOP_PLAYLIST_PERIOD, homeSongsTopSortMenuOrderKey, "top" )
    val downloadAllDialog = DownloadAllSongsDialog(::getRemoteSongs)
    val deleteDownloadsDialog = DeleteAllDownloadedSongsDialog(::getRemoteSongs)
    val updateSongsDialog = UpdateSongDialog(batchTargets = ::getRemoteSongs)

    val hasUnmatchedSongs by remember {
        derivedStateOf {
            itemsOnDisplayState.any { it.isUnmatched }
        }
    }

    val localMatchButton = remember {
        object : MenuIcon, Descriptive {
            override val iconId: Int = R.drawable.alert
            override val messageId: Int = R.string.song_matching_action_open
            @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
            override fun onShortClick() { openMatch() }
        }
    }

    val toolbarOrder = rememberHomeSongsToolbarOrder(builtInPlaylist)
    val addPlaylistAction = homeSongPlaylistAction(
        toolbarOrder.visible, { builtInPlaylist }, queueMenuState, ::getSongs, exportDialog, importMenu, addToPlaylist,
    )
    val buttons = homeSongsToolbarButtons(
        toolbarOrder = toolbarOrder,
        itemSize = itemSize,
        builtInPlaylist = builtInPlaylist,
        isOffline = { offlineMode },
        isThemePreview = isThemePreview,
        hasPlayer = binder != null,
        matchRunning = runningMatch != null,
        hasUnmatchedSongs = { hasUnmatchedSongs },
        hasStreamingData = { hasStreamingData },
        getSongs = ::getSongs,
        getRemoteSongs = ::getRemoteSongs,
        visibleSongs = ::visibleSongs,
        hasEligibleSelection = hasEligibleSelection,
        itemSelector = itemSelector,
        topPlaylists = topPlaylists,
        songSort = songSort,
        isCustomSort = { songSort.sortBy == SongSortBy.Custom },
        positionLock = positionLock,
        search = search,
        locator = locator,
        downloadAllDialog = downloadAllDialog,
        deleteDownloadsDialog = deleteDownloadsDialog,
        updateSongsDialog = updateSongsDialog,
        shuffle = shuffle,
        smartShuffle = smartShuffle,
        playNext = playNext,
        enqueue = enqueue,
        addToFavorite = addToFavorite,
        addPlaylistAction = addPlaylistAction,
        cacheExportAction = cacheExport.action,
        smartTrash = smartTrash,
        localMatchButton = localMatchButton,
    )

    val header: @Composable (MutableFloatState, MutableIntState) -> Unit = { titleOffsetState, titleHeightState ->
        HomeSongsHeader(
            titleOffsetState = titleOffsetState,
            titleHeightState = titleHeightState,
            search = search,
            songCount = { itemsOnDisplayState.size },
            showRecommendations = showRecommendations,
            isRecommendationsLoading = isRecommendationsLoading,
            recommendationCount = recommendationsOnDisplay.value.size,
            buttons = buttons,
            builtInPlaylist = builtInPlaylist,
            showOnDeviceChip = showOnDeviceChip,
            showOriginFilter = showOriginFilter,
            filterBy = { filterBy },
            onPlaylistChanged = { builtInPlaylist = it },
            onFilterChanged = { filterBy = it },
        ) {
            HomeSongsToolbarDialogs(
                queueMenuState = queueMenuState,
                importMenu = importMenu,
                exportDialog = exportDialog,
                cacheExport = cacheExport,
                downloadAllDialog = downloadAllDialog,
                deleteDownloadsDialog = deleteDownloadsDialog,
                updateSongsDialog = updateSongsDialog,
                smartTrash = smartTrash,
            )
        }
    }

    val headerHeightState = remember { mutableIntStateOf(0) }
    val headerHeight by headerHeightState
    val headerOffsetState = remember { mutableFloatStateOf(0f) }
    val headerOffset by headerOffsetState

    val nestedScrollConnection = rememberHomeHeaderConnection(
        headerHeight, headerOffsetState, itemsOnDisplayState.isNotEmpty(), scrollState = lazyGridState,
    )

    val floatingBackdrop = rememberGlassFloatingActionBackdrop()

    Box(
        modifier = Modifier.appearanceBackground()
            .fillMaxHeight()
            .fillMaxWidth()
            .nestedScroll(nestedScrollConnection)
    ) {
        HomeChromeLayout(Modifier.fillMaxSize(), header = {
            HomeCollapsingHeader(
                headerOffset = headerOffsetState,
                headerHeight = headerHeightState,
                topContentInset = topContentInsetProvider,
            ) { header(headerOffsetState, headerHeightState) }
        }) {
            Column( Modifier.fillMaxSize().glassFloatingActionContent(floatingBackdrop) ) {
                val headerPadding = with(LocalDensity.current) { headerHeight.toDp() }
                when( builtInPlaylist ) {
                    BuiltInPlaylist.OnDevice -> OnDeviceSong(
                        navController, lazyGridState, itemSelector, search, itemsOnDisplayState, itemSize,
                        headerPadding, scrollContentInsetProvider,
                    )
                    else -> {
                        val songsContent: @Composable () -> Unit = {
                            HomeSongs(
                                navController, builtInPlaylist, lazyGridState, itemSize, itemSelector, search, itemsOnDisplayState,
                                recommendationsOnDisplay = recommendationsOnDisplay,
                                onRecommendationsLoadingChange = { loading -> isRecommendationsLoading = loading },
                                isRecommendationEnabled = showRecommendations,
                                onRecommendationLoadFinished = { count ->
                                    if (reportRecommendationResult) {
                                        reportRecommendationResult = false
                                        showSmartShuffleResult(count)
                                    }
                                },
                                refreshKey = songsRefreshKey,
                                headerPadding = headerPadding,
                                topContentInsetProvider = scrollContentInsetProvider,
                                sourceFilter = sourceFilter,
                                includeDeviceSongs = includeDeviceSongs,
                            )
                        }
                        if (includeDeviceSongs && !isThemePreview) DeviceLibraryPullRefresh(enabled = true, content = songsContent)
                        else songsContent()
                    }
                }
            }
        }
        GlassFloatingActions(floatingBackdrop) {
            HomeSongsFloatingActions(
                lazyGridState = lazyGridState,
                onSearch = { navController.navigate(NavRoutes.search.name) },
                onSettings = { navController.navigate(NavRoutes.settings.name) },
            )
        }
    }
}

@Composable
private fun currentHomeSongMatch(matchScopeKey: String, isThemePreview: Boolean): SongMatchState? {
    val currentSongMatch by SongMatch.state.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val matchResults by SongMatch.results.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    return if (isThemePreview) null else {
        currentSongMatch?.takeIf { it.scopeKey == matchScopeKey } ?: matchResults[matchScopeKey]
    }
}

private data class HomeSongFilters(
    val playlist: MutableState<BuiltInPlaylist>,
    val filter: MutableState<FilterBy>,
    val showOriginFilter: Boolean,
    val sourceFilter: FilterBy,
    val showOnDeviceChip: Boolean,
    val includeDeviceSongs: Boolean,
)

@Composable
private fun rememberHomeSongFilters(): HomeSongFilters {
    val playlistState = rememberPreference(builtInPlaylistKey, BuiltInPlaylist.All)
    var builtInPlaylist by playlistState
    val filterState = rememberPreference(filterByKey, FilterBy.All)
    val filterBy by filterState
    val showOriginFilter = builtInPlaylist.hasSongOriginFilter(isYouTubeSyncEnabled())
    val sourceFilter = if (showOriginFilter) filterBy else FilterBy.All
    val onDeviceTabEnabled by rememberPreference(showOnDevicePlaylistKey, true)
    val deviceLibraryAvailable = deviceLibraryEnabled()
    val showOnDeviceChip = deviceLibraryAvailable && onDeviceTabEnabled
    val includeDeviceSongs = deviceLibraryAvailable && builtInPlaylist.includesDeviceLibrarySongs() &&
        sourceFilter != FilterBy.YoutubeLibrary
    val showHistoryChip by rememberPreference(showHistoryPlaylistKey, true)
    LaunchedEffect(showOnDeviceChip, showHistoryChip, builtInPlaylist) {
        if ((!showOnDeviceChip && builtInPlaylist == BuiltInPlaylist.OnDevice) ||
            (!showHistoryChip && builtInPlaylist == BuiltInPlaylist.History)
        ) {
            builtInPlaylist = BuiltInPlaylist.All
        }
    }
    return HomeSongFilters(
        playlistState, filterState, showOriginFilter, sourceFilter, showOnDeviceChip, includeDeviceSongs,
    )
}

@UnstableApi
@Composable
private fun homeSongLocator(
    lazyGridState: LazyGridState,
    visibleSongs: () -> List<Song>,
    builtInPlaylist: () -> BuiltInPlaylist,
) = Locator.forList(lazyGridState) { id ->
    val songs = visibleSongs()
    val index = songs.indexOfFirst { it.id == id }
    if (index < 0 || builtInPlaylist() != BuiltInPlaylist.OnDevice) index
    else index + (lazyGridState.layoutInfo.totalItemsCount - songs.size).coerceAtLeast(0)
}

@UnstableApi
private fun queueHomeSongs(
    binder: PlayerServiceModern.Binder?,
    context: Context,
    getSongs: () -> List<Song>,
    itemSelector: ItemSelector<Song>,
    queueMenuState: MenuState,
    builtInPlaylist: () -> BuiltInPlaylist,
    recommendationsOnDisplay: State<Set<String>>,
    playNext: Boolean,
) {
    val player = binder?.player ?: return
    val selected = getSongs()
    val songs = selected.filterNot(Song::isUnmatched)
    if (songs.isEmpty()) {
        if (selected.isNotEmpty()) Toaster.w(R.string.player_matching_required_message)
        return
    }
    val endSelection = itemSelector.captureSelectionCompletion()
    val menuKey = queueMenuState.transitionKey
    val source = builtInPlaylist()
    val recommendationIds = recommendationsOnDisplay.value
    NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
        val items = withContext(NzikDispatchers.DATA) {
            songs.map { it.homePlaybackItem(source, recommendationIds) }
        }
        val queued = if (playNext) player.addNextOffMain(items, context)
            else player.enqueueOffMain(items, context)
        if (queued) {
            endSelection()
            if (queueMenuState.isCurrentMenu(menuKey)) queueMenuState.hide()
        }
    }
}

@UnstableApi
@Composable
private fun rememberHomeStreamingData(
    builtInPlaylist: BuiltInPlaylist,
    isThemePreview: Boolean,
    binder: PlayerServiceModern.Binder?,
): State<Boolean> {
    val showStreamingCleanup = builtInPlaylist == BuiltInPlaylist.Offline && !isThemePreview
    return remember(binder, showStreamingCleanup) {
        if (!showStreamingCleanup || binder == null) flowOf(false) else {
            binder.streamingCacheTotals.map { (it?.bytes ?: 0L) > 0L && binder.streamingCleanupCache != null }
                .distinctUntilChanged()
        }
    }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)
}

@Composable
private fun homeSongSort(builtInPlaylist: BuiltInPlaylist, sortMenuIds: List<String>) = when (builtInPlaylist) {
    BuiltInPlaylist.Favorites -> Sort(
        Preference.HOME_SONGS_FAVORITES_SORT_BY, Preference.HOME_SONGS_FAVORITES_SORT_ORDER,
        homeSongsFavoritesSortMenuOrderKey, "favs", optionIds = sortMenuIds,
    )
    BuiltInPlaylist.Offline -> Sort(
        Preference.HOME_SONGS_OFFLINE_SORT_BY, Preference.HOME_SONGS_OFFLINE_SORT_ORDER,
        homeSongsCachedSortMenuOrderKey, "off", optionIds = sortMenuIds,
    )
    BuiltInPlaylist.Downloaded -> Sort(
        Preference.HOME_SONGS_DOWNLOADED_SORT_BY, Preference.HOME_SONGS_DOWNLOADED_SORT_ORDER,
        homeSongsDownloadedSortMenuOrderKey, "dl", optionIds = sortMenuIds,
    )
    BuiltInPlaylist.History -> Sort(
        Preference.HOME_SONGS_HISTORY_SORT_BY, Preference.HOME_SONGS_HISTORY_SORT_ORDER,
        homeSongsHistorySortMenuOrderKey, "history", optionIds = sortMenuIds,
    )
    BuiltInPlaylist.Top -> Sort( Preference.HOME_SONGS_TOP_SORT_BY, Preference.HOME_SONGS_TOP_SORT_ORDER, homeSongsTopSortMenuOrderKey, "top" )
    BuiltInPlaylist.OnDevice -> Sort(
        Preference.HOME_ON_DEVICE_SONGS_SORT_BY, Preference.HOME_ON_DEVICE_SONGS_SORT_ORDER,
        homeSongsOnDeviceSortMenuOrderKey, "dev", optionIds = sortMenuIds,
    )
    BuiltInPlaylist.Disliked -> Sort(
        Preference.HOME_SONGS_DISLIKED_SORT_BY, Preference.HOME_SONGS_DISLIKED_SORT_ORDER,
        homeSongsDislikedSortMenuOrderKey, "disliked", optionIds = sortMenuIds,
    )
    BuiltInPlaylist.All -> Sort(
        Preference.HOME_SONGS_SORT_BY, Preference.HOME_SONGS_SORT_ORDER,
        homeSongsAllSortMenuOrderKey, "all", optionIds = sortMenuIds,
    )
}

@UnstableApi
@Composable
private fun homeSongPlaylistAction(
    visibleToolbarOrder: List<String>,
    builtInPlaylist: () -> BuiltInPlaylist,
    queueMenuState: MenuState,
    getSongs: () -> List<Song>,
    exportDialog: ExportSongsToCSVDialog,
    importMenu: ImportPlaylistFormatDialog,
    addToPlaylist: PlaylistsMenu,
) = rememberCollectionAddAction(
    sourceId = builtInPlaylist().name,
    menuState = queueMenuState,
    canImportCollection = "import_menu" in visibleToolbarOrder &&
        (builtInPlaylist() == BuiltInPlaylist.All || builtInPlaylist() == BuiltInPlaylist.Favorites),
    hasTracks = "add_to_playlist" in visibleToolbarOrder && getSongs().isNotEmpty(),
    supportsAdd = "add_to_playlist" in visibleToolbarOrder,
    supportsExport = "export_dialog" in visibleToolbarOrder && builtInPlaylist() != BuiltInPlaylist.OnDevice,
    importFromCurrentCollection = false,
    canExport = "export_dialog" in visibleToolbarOrder && builtInPlaylist() != BuiltInPlaylist.OnDevice && getSongs().isNotEmpty(),
    openExport = exportDialog::onShortClick,
    importDialogOpen = importMenu.isOpen,
    openImport = importMenu::open,
    openPicker = addToPlaylist::openPicker,
)
