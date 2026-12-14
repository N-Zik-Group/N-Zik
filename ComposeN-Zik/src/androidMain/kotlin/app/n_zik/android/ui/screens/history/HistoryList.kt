package app.n_zik.android.ui.screens.history

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastDistinctBy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import timber.log.Timber

import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.Sort
import app.n_zik.android.components.glass.GlassToolbarRow
import app.n_zik.android.components.menu.song.SongItemMenu
import app.n_zik.android.components.navigation.LocalSideRailContentInsets
import app.n_zik.android.components.navigation.TopOverlayContentPadding
import app.n_zik.android.components.navigation.rememberPageChromeContentPadding
import app.n_zik.android.components.rememberSongRowArtistCredits
import app.n_zik.android.components.rememberSongRowMetadataFlow
import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.components.search.SearchEmptySpace
import app.n_zik.android.components.search.SearchHistorySection
import app.n_zik.android.components.search.SearchHistoryStore
import app.n_zik.android.components.search.SearchResultsViewport
import app.n_zik.android.components.search.filterSearchHistory
import app.n_zik.android.components.search.matchesCollectionSearch
import app.n_zik.android.components.search.rememberSearchHistory
import app.n_zik.android.components.settings.common.rememberSettingsSearchFocus
import app.n_zik.android.components.settings.common.settingsSearchDescription
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.components.tab.Search
import app.n_zik.android.components.ui.UiRetryButton
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.core.database.PlaylistStateManager
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.ondevice.deviceLibraryEnabled
import app.n_zik.android.core.ondevice.observeDeviceLibrary
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.HistorySortOrder
import app.n_zik.android.enums.HistoryType
import app.n_zik.android.enums.PlaylistSwipeAction
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Song
import app.n_zik.android.typography
import app.n_zik.android.ui.components.ButtonsRow
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.ui.components.themed.HeaderWithIcon
import app.n_zik.android.utils.PlaybackSurface
import app.n_zik.android.utils.Preference
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.forcePlay
import app.n_zik.android.utils.fromSurface
import app.n_zik.android.utils.historySortMenuOrderKey
import app.n_zik.android.utils.historyTypeKey
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.pauseSearchHistoryKey
import app.n_zik.android.utils.player.enqueueFromSwipe
import app.n_zik.android.utils.player.playNextFromSwipe
import app.n_zik.android.utils.playlistSwipeLeftActionKey
import app.n_zik.android.utils.playlistSwipeRightActionKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.semiBold

@kotlin.OptIn(ExperimentalTextApi::class)
@OptIn(UnstableApi::class)
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun HistoryList(
    navController: NavController,
    topContentInsetProvider: () -> Dp,
) {
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(context)
    val lazyListState = rememberLazyListState()

    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)

    val search = Search(lazyListState, initialVisible = true)

    val searchFocus = rememberSettingsSearchFocus(search.isFocused, search.inputValue.isBlank())

    val isHistoryPaused by rememberPreference(pauseSearchHistoryKey, false)
    val savedSearches = rememberSearchHistory(SearchHistoryStore.PAGE_HISTORY, isHistoryPaused)
    val historyMatches = filterSearchHistory(savedSearches.value, search.inputValue)

    fun recordHistoryQuery(input: String = search.inputValue) {
        val query = input.trim()
        if (query.isEmpty() || isHistoryPaused) return
        savedSearches.value =
            SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_HISTORY, query)
    }

    LaunchedEffect(search.isFocused) {
        if (search.isFocused) {
            lazyListState.scrollToItem(0, 0)
        }
    }
    LaunchedEffect(search.isVisible) {
        if (!search.isVisible) search.isVisible = true
    }

    var selectedHistoryType by rememberPreference(historyTypeKey, HistoryType.History)
    val youtubeHistory = rememberYouTubeHistory(selectedHistoryType)
    val historyPage = youtubeHistory.page
    var activityMode by rememberSaveable { mutableStateOf(true) }
    val buttonsList = mutableListOf(
        HistoryView.Activity to stringResource(R.string.history_activity),
        HistoryView.Songs to stringResource(R.string.library_songs_title),
    )
    if (youtubeHistory.isAvailable) {
        buttonsList += HistoryView.YouTube to stringResource(R.string.sync_youtube_history_title)
    }
    val historyType = if (youtubeHistory.isAvailable) selectedHistoryType else HistoryType.History

    val sort = Sort<HistorySortOrder>(Preference.HISTORY_SORT_BY, Preference.HISTORY_SORT_ORDER, historySortMenuOrderKey, "hist")

    sort.onDeviceCriterionAvailable = deviceLibraryEnabled() && historyType == HistoryType.History
    val deviceSort = sort.sortBy == HistorySortOrder.OnDevice
    val showActivity = historyType == HistoryType.History && activityMode && sort.sortBy == HistorySortOrder.DATE
    var expanded by remember(showActivity) { mutableStateOf(emptySet<String>()) }
    var localHistoryRetry by remember { mutableIntStateOf(0) }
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

    val query = search.filterQuery
    val visibleActivity = remember(activities, query) {
        if (query.isBlank()) activities else activities.filter { row ->
            row.sourceTitle?.contains(query, ignoreCase = true) == true || row.songs.any { it.matchesCollectionSearch(query) }
        }
    }
    val filteredEvents = remember(events, query, deviceSort) {
        events.mapValues { (_, details) ->
            val rows = if (deviceSort) details else details.fastDistinctBy { it.song.id }
            rows.filter { it.song.matchesCollectionSearch(query) }
        }.filterValues { it.isNotEmpty() }
    }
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
    val onlineHistoryCredits by rememberSongRowArtistCredits(onlineHistoryIds)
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
    val noSearchResults = query.isNotBlank() && when (historyType) {
        HistoryType.History -> if (showActivity) visibleActivity.isEmpty() else filteredEvents.isEmpty()
        HistoryType.YTMHistory -> filteredHistorySections.isEmpty()
    }

    SearchResultsViewport {
    Column (
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
            .padding(TopOverlayContentPadding(topContentInsetProvider))
    ) {
        Column(Modifier.padding(LocalSideRailContentInsets.current.asPaddingValues())) {
            AnimatedVisibility(
                visible = searchFocus.titleVisible,
                enter = expandVertically(tween(250)) + fadeIn(tween(250)),
                exit = shrinkVertically(tween(250)) + fadeOut(tween(250)),
            ) {
                HeaderWithIcon(
                    title = stringResource(R.string.library_history_title),
                    iconId = R.drawable.history,
                    enabled = false,
                    showIcon = true,
                    modifier = Modifier,
                    onClick = {}
                )
            }

            settingsSearchDescription(searchFocus) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ButtonsRow(
                        chips = buttonsList,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp),
                        currentValue = when {
                            historyType == HistoryType.YTMHistory -> HistoryView.YouTube
                            showActivity -> HistoryView.Activity
                            else -> HistoryView.Songs
                        },
                        onValueUpdate = {
                            selectedHistoryType = if (it == HistoryView.YouTube) HistoryType.YTMHistory else HistoryType.History
                            activityMode = it == HistoryView.Activity
                            if (activityMode) sort.sortBy = HistorySortOrder.DATE
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        modifier = Modifier.padding(end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassToolbarRow(actionCount = 1) {
                            sort.ToolBarButton()
                        }
                    }
                }
            }

            search.SearchBar(this@Column, onSearch = { recordHistoryQuery() })
        }

        val forceShimmer = forceLoadingShimmerPreview()
        val isLoading = forceShimmer || when (historyType) {
            HistoryType.History -> loadedEvents == null
            HistoryType.YTMHistory -> waitingForMarkers || (historyPage == null && (youtubeHistory.isLoading || !youtubeHistory.didRefreshFail))
        }
        val loadFailed = when (historyType) {
            HistoryType.History -> loadedEvents?.isFailure == true
            HistoryType.YTMHistory -> youtubeHistory.didRefreshFail && !youtubeHistory.isLoading
        }
        val showKnownHistoryShimmer = forceShimmer && when (historyType) {
            HistoryType.History -> if (showActivity) visibleActivity.isNotEmpty() else filteredEvents.isNotEmpty()
            HistoryType.YTMHistory -> filteredHistorySections.isNotEmpty()
        }
        val historyFailureWithoutCache = loadFailed &&
            (historyType == HistoryType.History || historyPage == null)
        val showRetry = loadFailed && !forceShimmer && !(search.isFocused && search.inputValue.isBlank())
        val savedSearchSection: @Composable () -> Unit = {
            SearchHistorySection(
                visible = search.isFocused && historyMatches.isNotEmpty(),
                queries = historyMatches,
                allQueries = savedSearches.value,
                onQueryClick = { search.input = TextFieldValue(it); recordHistoryQuery(it); search.isFocused = false },
                onQueryDelete = {
                    savedSearches.value = SearchHistoryStore.delete(context.preferences, SearchHistoryStore.PAGE_HISTORY, it)
                },
                onQueryDeleteAll = {
                    savedSearches.value = SearchHistoryStore.deleteAll(context.preferences, SearchHistoryStore.PAGE_HISTORY)
                },
            )
        }
        val failureContent: @Composable (Modifier) -> Unit = { modifier ->
            Column(
                modifier = modifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BasicText(
                    text = stringResource(when {
                        historyType != HistoryType.YTMHistory -> R.string.common_load_failed
                        !isOnline -> R.string.common_load_failed_no_connection
                        youtubeHistory.removalFailed -> R.string.history_youtube_remove_failed
                        historyPage?.complete == false -> R.string.history_youtube_incomplete
                        else -> R.string.common_load_failed
                    }),
                    style = typography().m.semiBold.copy(color = colorPalette().textSecondary),
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                UiRetryButton(onClick = {
                    if (historyType == HistoryType.History) localHistoryRetry++ else youtubeHistory.retry()
                })
            }
        }

        SearchEmptyFeedback(
            query = query,
            empty = noSearchResults,
            loading = isLoading || loadFailed
        )

        Column(
            modifier = Modifier
                .weight(1f)
        ) {
            if (isLoading && !showKnownHistoryShimmer) {
                HistoryListLoading(
                    activity = showActivity,
                    showOffline = historyType == HistoryType.YTMHistory && !isOnline && !forceShimmer,
                    forceShimmer = forceShimmer,
                    lazyListState = lazyListState,
                    contentAlpha = { searchFocus.contentAlpha },
                )
            } else if (historyFailureWithoutCache) {
                HistoryListFailure(lazyListState, savedSearchSection, showRetry, failureContent)
            } else if (!loadFailed && (
                (search.inputValue.isBlank() && historyMatches.isEmpty() && historyType == HistoryType.History && events.isEmpty() && activities.isEmpty()) ||
                (search.inputValue.isBlank() && historyMatches.isEmpty() && historyType == HistoryType.YTMHistory && historyPage?.sections.isNullOrEmpty())
            )) {
                HistoryListEmpty { searchFocus.contentAlpha }
            } else {
                val allHistorySongs = remember(events, activities) {
                    (events.values.flatten().map { it.song } + activities.flatMap { it.songs }).distinctBy { it.id }
                }
                val allHistorySongIds = remember(allHistorySongs) { allHistorySongs.map { it.id } }
                val likeStatesMap by remember(allHistorySongIds) {
                    LikeStateManager.getLikeStates(allHistorySongIds)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
                val playlistStatesMap by remember(allHistorySongIds) {
                    PlaylistStateManager.getPlaylistStates(allHistorySongIds)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

                val downloadsMapState by MyDownloadHelper.downloads.collectAsStateWithLifecycle(initialValue = MyDownloadHelper.downloads.value, context = NzikDispatchers.DATA)
                val downloadedIds by remember {
                    derivedStateOf {
                        downloadsMapState.values
                            .filter { it.state == Download.STATE_COMPLETED }
                            .mapTo(HashSet()) { it.request.id }
                    }
                }
                val downloadStatesMap by remember(allHistorySongs) {
                    derivedStateOf {
                        allHistorySongs.associate { song ->
                            song.id to if (song.id in downloadedIds) DownloadedStateMedia.DOWNLOADED else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
                        }
                    }
                }

                val playlistSwipeLeftAction by rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
                val playlistSwipeRightAction by rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)

                CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
                LazyColumn(
                    state = lazyListState,
                    contentPadding = rememberPageChromeContentPadding(topInsetProvider = { 0.dp }),
                    modifier = Modifier
                        .background(colorPalette().background0)
                        .fillMaxSize()
                ) {
                    item(key = "search_history") { savedSearchSection() }
                    if (showRetry) item(key = "history_error") {
                        failureContent(Modifier.fillMaxWidth().padding(vertical = 12.dp))
                    }

                    if (noSearchResults && !loadFailed) {
                        item(key = "search_no_results") {
                            SearchEmptySpace(fillRemainingViewport = true)
                        }
                    }
                    if (historyType == HistoryType.History) {
                        localHistoryRows(
                            events = filteredEvents,
                            activity = visibleActivity.takeIf { showActivity },
                            expanded = expanded,
                            toggle = { id -> expanded = if (id in expanded) expanded - id else expanded + id },
                            forceShimmer = forceShimmer,
                            contentAlpha = { searchFocus.contentAlpha },
                            navController = navController,
                            isLiked = { likeStatesMap[it] },
                            inPlaylist = { playlistStatesMap[it] },
                            downloadState = { downloadsMapState[it]?.state ?: Download.STATE_STOPPED },
                            downloadedState = { downloadStatesMap[it] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED },
                            swipeLeftAction = { playlistSwipeLeftAction },
                            swipeRightAction = { playlistSwipeRightAction },
                            onPlayNext = { binder?.player.playNextFromSwipe(it.fromSurface(PlaybackSurface.History)) },
                            onEnqueue = { binder?.player?.enqueueFromSwipe(it.fromSurface(PlaybackSurface.History)) },
                            onPlay = { song ->
                                recordHistoryQuery()
                                binder?.player?.forcePlay(song.asMediaItem.fromSurface(PlaybackSurface.History))
                            },
                        )
                    }

                    if (historyType == HistoryType.YTMHistory) {
                        onlineHistoryRows(
                            sections = filteredHistorySections,
                            history = youtubeHistory,
                            forceShimmer = forceShimmer,
                            contentAlpha = { searchFocus.contentAlpha },
                            navController = navController,
                            downloadsMapState = { downloadsMapState },
                            downloadStatesMap = { downloadStatesMap },
                            storedOnlineHistorySongs = { storedOnlineHistorySongs },
                            onlineHistoryCredits = { onlineHistoryCredits },
                            likeStatesMap = { likeStatesMap },
                            playlistStatesMap = { playlistStatesMap },
                            swipeLeftAction = { playlistSwipeLeftAction },
                            swipeRightAction = { playlistSwipeRightAction },
                            onPlayNext = { binder?.player.playNextFromSwipe(it.fromSurface(PlaybackSurface.History)) },
                            onEnqueue = { binder?.player?.enqueueFromSwipe(it.fromSurface(PlaybackSurface.History)) },
                            onPlay = { binder?.player?.forcePlay(it.fromSurface(PlaybackSurface.History)) },
                            recordQuery = { recordHistoryQuery() },
                            showSongMenu = { song, mediaItem ->
                                menuState.display {
                                    SongItemMenu(
                                        navController = navController,
                                        song = song,
                                        sourceMediaItem = { mediaItem },
                                    ).MenuComponent()
                                }
                            },
                        )
                    }
                }
                }
            }
        }
    }
}
}
