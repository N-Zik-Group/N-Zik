package app.n_zik.android.feature.history.screen.list

import android.content.Context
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.map
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.header.TopOverlayContentPadding
import app.n_zik.android.app.navigation.rail.LocalSideRailContentInsets
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.ondevice.deviceLibraryEnabled
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.historySortMenuOrderKey
import app.n_zik.android.data.settings.historyTypeKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.buttons.text.ButtonsRow
import app.n_zik.android.design.glass.toolbar.GlassToolbarRow
import app.n_zik.android.design.header.HeaderWithIcon
import app.n_zik.android.design.loading.OfflineContent
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.history.screen.local.localHistoryRows
import app.n_zik.android.feature.history.screen.online.onlineHistoryRows
import app.n_zik.android.feature.history.screen.online.rememberYouTubeHistory
import app.n_zik.android.feature.library.options.HistorySortOrder
import app.n_zik.android.feature.library.options.HistoryType
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.library.songs.menu.SongItemMenu
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.search.components.feedback.SearchResultsViewport
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.history.filterSearchHistory
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.feature.settings.components.common.search.SettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.settingsSearchDescription
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.playback.controls.playNextFromSwipe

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
    val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(context)
    var selectedHistoryType by rememberPreference(historyTypeKey, HistoryType.History)
    val youtubeHistory = rememberYouTubeHistory(selectedHistoryType)
    val historyPage = youtubeHistory.page
    var activityMode by rememberSaveable { mutableStateOf(true) }
    val buttonsList = historyViews(youtubeHistory.isAvailable)
    val historyType = if (youtubeHistory.isAvailable) selectedHistoryType else HistoryType.History
    val sort = Sort<HistorySortOrder>(Preference.HISTORY_SORT_BY, Preference.HISTORY_SORT_ORDER, historySortMenuOrderKey, "hist")

    sort.onDeviceCriterionAvailable = deviceLibraryEnabled()
    val showActivity = historyType == HistoryType.History && activityMode && sort.sortBy == HistorySortOrder.DATE
    val view = currentHistoryView(historyType, showActivity)
    val forceShimmer = forceLoadingShimmerPreview()
    val lazyListState = rememberHistoryListState(view, forceShimmer)
    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
    val search = Search(lazyListState, initialVisible = true)
    val searchFocus = rememberSettingsSearchFocus(search.isFocused, search.inputValue.isBlank())

    val isHistoryPaused by rememberPreference(pauseSearchHistoryKey, false)
    val savedSearches = rememberSearchHistory(SearchHistoryStore.PAGE_HISTORY, isHistoryPaused)
    val historyMatches = filterSearchHistory(savedSearches.value, search.inputValue)

    val recordQuery: (String) -> Unit = { query ->
        recordHistoryQuery(context, query, savedSearches) { isHistoryPaused }
    }

    HistorySearchEffects(search, lazyListState)

    val expanded = remember(showActivity) { mutableStateOf(emptySet<String>()) }
    var localHistoryRetry by remember { mutableIntStateOf(0) }
    val query = search.filterQuery
    val local = rememberLocalHistoryData(sort, showActivity, parentalControlEnabled, localHistoryRetry, query)
    val online = rememberOnlineHistoryData(historyPage, parentalControlEnabled, query)
    val data = HistoryData(historyType, showActivity, local, online, youtubeHistory)
    val noSearchResults = query.isNotBlank() && data.noMatches
    SearchResultsViewport {
        Column (
            modifier = Modifier
                .background(colorPalette().background0)
                .fillMaxHeight()
                .fillMaxWidth()
                .padding(TopOverlayContentPadding(topContentInsetProvider))
        ) {
            HistoryHeader(
                searchFocus, search, buttonsList, view, historyType, sort,
                onViewChange = {
                    selectedHistoryType = if (it == HistoryView.YouTube) HistoryType.YTMHistory else HistoryType.History
                    activityMode = it == HistoryView.Activity
                    if (activityMode) sort.sortBy = HistorySortOrder.DATE
                },
                onSearch = { recordQuery(search.inputValue) },
            )
            val status = data.status
            val isLoading = forceShimmer || status.loading
            val loadFailed = status.failed
            val showRetry = shouldRetryHistory(loadFailed, forceShimmer, search)
            val savedSearchSection: @Composable () -> Unit = {
                SearchHistorySection(
                    visible = search.isFocused && historyMatches.isNotEmpty(),
                    queries = historyMatches,
                    allQueries = savedSearches.value,
                    onQueryClick = { search.input = TextFieldValue(it); recordQuery(it); search.isFocused = false },
                    onQueryDelete = {
                        savedSearches.value = SearchHistoryStore.delete(context.preferences, SearchHistoryStore.PAGE_HISTORY, it)
                    },
                    onQueryDeleteAll = {
                        savedSearches.value = SearchHistoryStore.deleteAll(context.preferences, SearchHistoryStore.PAGE_HISTORY)
                    },
                )
            }
            val failureContent: @Composable (Modifier) -> Unit = { modifier ->
                HistoryRetryStatus(
                    modifier, historyType == HistoryType.YTMHistory, isOnline,
                    youtubeHistory.removalFailed, historyPage?.complete == false,
                ) {
                    if (historyType == HistoryType.History) localHistoryRetry++ else youtubeHistory.retry()
                }
            }

            SearchEmptyFeedback(
                query = query,
                empty = noSearchResults,
                loading = isLoading || loadFailed
            )

            HistoryResults(
                navController, data, expanded, view, lazyListState, searchFocus, savedSearchSection, failureContent,
                showRetry, noSearchResults,
                searching = search.inputValue.isNotBlank() || (search.isFocused && historyMatches.isNotEmpty()),
                forceShimmer = forceShimmer,
                isOnline = isOnline,
                recordQuery = { recordQuery(search.inputValue) },
            )
        }
    }
}

@Composable
private fun historyViews(includeOnline: Boolean): List<Pair<HistoryView, String>> {
    val buttonsList = mutableListOf(
        HistoryView.Activity to stringResource(R.string.history_activity),
        HistoryView.Songs to stringResource(R.string.library_songs_title),
    )
    if (includeOnline) {
        buttonsList += HistoryView.YouTube to stringResource(R.string.sync_youtube_history_title)
    }
    return buttonsList
}

@Composable
private fun HistorySearchEffects(search: Search, lazyListState: LazyListState) {
    LaunchedEffect(search.isFocused) {
        if (search.isFocused) {
            lazyListState.scrollToItem(0, 0)
        }
    }
    LaunchedEffect(search.isVisible) {
        if (!search.isVisible) search.isVisible = true
    }
}

private fun recordHistoryQuery(
    context: Context,
    input: String,
    savedSearches: MutableState<List<String>>,
    isPaused: () -> Boolean,
) {
    val query = input.trim()
    if (query.isEmpty() || isPaused()) return
    savedSearches.value =
        SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_HISTORY, query)
}

private fun shouldRetryHistory(loadFailed: Boolean, forceShimmer: Boolean, search: Search): Boolean =
    loadFailed && !forceShimmer && !(search.isFocused && search.inputValue.isBlank())

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
private fun HistoryHeader(
    searchFocus: SettingsSearchFocus,
    search: Search,
    buttonsList: List<Pair<HistoryView, String>>,
    view: HistoryView,
    historyType: HistoryType,
    sort: Sort<HistorySortOrder>,
    onViewChange: (HistoryView) -> Unit,
    onSearch: () -> Unit,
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
                    contentPadding = PaddingValues(start = 16.dp),
                    currentValue = view,
                    onValueUpdate = onViewChange,
                    modifier = Modifier.weight(1f)
                )
                if (historyType.showsHistorySort()) Row(
                    modifier = Modifier.padding(end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassToolbarRow(actionCount = 1) {
                        sort.ToolBarButton()
                    }
                }
            }
        }

        search.SearchBar(this@Column, onSearch = onSearch)
    }
}

private fun currentHistoryView(type: HistoryType, showActivity: Boolean): HistoryView = when {
    type == HistoryType.YTMHistory -> HistoryView.YouTube
    showActivity -> HistoryView.Activity
    else -> HistoryView.Songs
}

private class HistoryRowContent(
    val rows: LazyListScope.(Boolean) -> Unit,
    val downloads: Map<String, DownloadedStateMedia>,
)

@kotlin.OptIn(ExperimentalTextApi::class)
@OptIn(UnstableApi::class)
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
private fun historyRowContent(
    navController: NavController,
    data: HistoryData,
    expandedState: MutableState<Set<String>>,
    searchFocus: SettingsSearchFocus,
    recordHistoryQuery: () -> Unit,
): HistoryRowContent {
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    var expanded by expandedState
    val historyType = data.type
    val events = data.local.events
    val activities = data.local.activities
    val onlineHistoryIds = data.online.ids
    val allHistorySongIds = remember(historyType, events, activities, onlineHistoryIds) {
        if (historyType == HistoryType.YTMHistory) onlineHistoryIds
        else (events.values.flatten().map { it.song.id } + activities.flatMap { row -> row.songs.map { it.id } }).distinct()
    }
    val likeStatesMap by remember(allHistorySongIds) {
        LikeStateManager.getLikeStates(allHistorySongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val playlistStatesMap by remember(allHistorySongIds) {
        PlaylistStateManager.getPlaylistStates(allHistorySongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    val downloadsMapState by MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(initialValue = MyDownloadHelper.visibleDownloads.value, context = NzikDispatchers.DATA)
    val downloadStatesMap by remember(allHistorySongIds) {
        derivedStateOf {
            allHistorySongIds.associateWith { historyDownloadState(downloadsMapState[it]?.state) }
        }
    }

    val playlistSwipeLeftAction by rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
    val playlistSwipeRightAction by rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)

    val rows: LazyListScope.(Boolean) -> Unit = { preview ->
        if (historyType == HistoryType.History) {
            localHistoryRows(
                events = data.local.filteredEvents,
                activity = data.local.visibleActivity.takeIf { data.activity },
                expanded = expanded,
                toggle = { id -> expanded = if (id in expanded) expanded - id else expanded + id },
                forceShimmer = preview,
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
                sections = data.online.filtered,
                history = data.youtube,
                forceShimmer = preview,
                contentAlpha = { searchFocus.contentAlpha },
                navController = navController,
                downloadsMapState = { downloadsMapState },
                storedOnlineHistorySongs = { data.online.stored },
                onlineHistoryCredits = { data.online.credits.value },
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
    return HistoryRowContent(rows, downloadStatesMap)
}

@Composable
private fun LoadedHistoryRows(
    content: HistoryRowContent,
    lazyListState: LazyListState,
    savedSearchSection: @Composable () -> Unit,
    showRetry: Boolean,
    failureContent: @Composable (Modifier) -> Unit,
    noSearchResults: Boolean,
    loadFailed: Boolean,
) {
    val rows = content.rows
    CompositionLocalProvider(LocalDownloadStatesMap provides content.downloads) {
        LazyColumn(
            state = lazyListState,
            contentPadding = rememberPageChromeContentPadding(topInsetProvider = { 0.dp }),
            modifier = Modifier.background(colorPalette().background0).fillMaxSize(),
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
            rows(false)
        }
    }
}

@kotlin.OptIn(ExperimentalTextApi::class)
@OptIn(UnstableApi::class)
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
private fun ColumnScope.HistoryResults(
    navController: NavController,
    data: HistoryData,
    expanded: MutableState<Set<String>>,
    view: HistoryView,
    lazyListState: LazyListState,
    searchFocus: SettingsSearchFocus,
    savedSearchSection: @Composable () -> Unit,
    failureContent: @Composable (Modifier) -> Unit,
    showRetry: Boolean,
    noSearchResults: Boolean,
    searching: Boolean,
    forceShimmer: Boolean,
    isOnline: Boolean,
    recordQuery: () -> Unit,
) {
    val status = data.status
    val isLoading = forceShimmer || status.loading
    val loadFailed = status.failed
    val showKnownHistoryShimmer = forceShimmer && !data.noMatches
    val historyFailureWithoutCache = status.failed && !status.cached
    val offline = data.offline(isOnline, forceShimmer)
    Box(Modifier.weight(1f).fillMaxWidth()) {
        var knownRows: (LazyListScope.() -> Unit)? = null
        val transition = rememberShimmerTransition(isLoading && !offline)
        transition.Content {
            if (offline) {
                OfflineContent(
                    modifier = Modifier.fillMaxSize()
                        .padding(rememberPageChromeContentPadding(topInsetProvider = { 0.dp }))
                        .graphicsLayer { alpha = searchFocus.contentAlpha }
                )
            } else if (historyFailureWithoutCache && !isLoading) {
                HistoryListFailure(lazyListState, savedSearchSection, showRetry, failureContent)
            } else if (showEmptyHistory(
                loading = isLoading,
                failed = loadFailed,
                searching = searching,
                noRows = data.noRows,
            )) {
                HistoryListEmpty { searchFocus.contentAlpha }
            } else if (!isLoading || showKnownHistoryShimmer) {
                val content = historyRowContent(navController, data, expanded, searchFocus, recordQuery)
                val rows = content.rows
                knownRows = { rows(true) }
                if (!isLoading) {
                    LoadedHistoryRows(content, lazyListState, savedSearchSection, showRetry, failureContent, noSearchResults, loadFailed)
                }
            }
        }
        HistoryListLoading(
            transition = transition,
            loading = isLoading && !offline,
            view = view,
            forceShimmer = forceShimmer,
            contentAlpha = { searchFocus.contentAlpha },
            knownRows = knownRows,
        )
    }
}
