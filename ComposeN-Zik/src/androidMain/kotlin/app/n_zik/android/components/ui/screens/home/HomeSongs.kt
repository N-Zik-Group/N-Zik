package app.n_zik.android.components.ui.screens.home

import app.n_zik.android.utils.player.playNextFromSwipe
import app.n_zik.android.compose.persist.persist
import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import app.n_zik.android.components.settings.appearance.preview.ThemePreviewDemo
import app.n_zik.android.components.navigation.rememberPageChromeContentPadding
import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.components.search.SearchNoResults
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.enums.BuiltInPlaylist
import app.n_zik.android.enums.DurationInMinutes
import app.n_zik.android.enums.FilterBy
import app.n_zik.android.enums.MaxTopPlaylistItems
import app.n_zik.android.enums.SongSortBy
import app.n_zik.android.models.Song
import app.n_zik.android.ui.components.tab.toolbar.Button
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.utils.Preference.HOME_SONGS_SORT_BY
import app.n_zik.android.utils.Preference.HOME_SONGS_SORT_ORDER
import app.n_zik.android.utils.Preference.HOME_SONGS_DISLIKED_SORT_BY
import app.n_zik.android.utils.Preference.HOME_SONGS_DISLIKED_SORT_ORDER
import app.n_zik.android.utils.Preference.HOME_SONGS_FAVORITES_SORT_BY
import app.n_zik.android.utils.Preference.HOME_SONGS_FAVORITES_SORT_ORDER
import app.n_zik.android.utils.Preference.HOME_SONGS_OFFLINE_SORT_BY
import app.n_zik.android.utils.Preference.HOME_SONGS_OFFLINE_SORT_ORDER
import app.n_zik.android.utils.Preference.HOME_SONGS_DOWNLOADED_SORT_BY
import app.n_zik.android.utils.Preference.HOME_SONGS_HISTORY_SORT_BY
import app.n_zik.android.utils.Preference.HOME_SONGS_DOWNLOADED_SORT_ORDER
import app.n_zik.android.utils.Preference.HOME_SONGS_HISTORY_SORT_ORDER
import app.n_zik.android.utils.Preference.HOME_SONGS_TOP_SORT_BY
import app.n_zik.android.utils.Preference.HOME_SONGS_TOP_SORT_ORDER
import app.n_zik.android.utils.Preference.HOME_SONGS_TOP_PLAYLIST_PERIOD
import app.n_zik.android.utils.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.utils.MaxTopPlaylistItemsKey
import app.n_zik.android.playback.utils.asSmartShuffleRecommendation
import app.n_zik.android.playback.utils.smartShuffleRecommendationIds
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.withHistorySource
import app.n_zik.android.utils.fromSurface
import app.n_zik.android.utils.PlaybackSurface
import app.n_zik.android.utils.player.enqueueFromSwipe
import app.n_zik.android.utils.excludeSongsWithDurationLimitKey
import app.n_zik.android.utils.forcePlayAtIndex
import app.n_zik.android.utils.homeSongsAllSortMenuOrderKey
import app.n_zik.android.utils.homeSongsCachedSortMenuOrderKey
import app.n_zik.android.utils.homeSongsDislikedSortMenuOrderKey
import app.n_zik.android.utils.homeSongsDownloadedSortMenuOrderKey
import app.n_zik.android.utils.homeSongsHistorySortMenuOrderKey
import app.n_zik.android.utils.homeSongsFavoritesSortMenuOrderKey
import app.n_zik.android.utils.homeSongsTopSortMenuOrderKey
import app.n_zik.android.utils.startPlaylistRowDownload
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.playlistindicatorKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.themed.n_zik.component.playlist.PositionLock
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.rememberSongRowArtistCredits
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.components.Sort
import app.n_zik.android.components.song.PeriodSelector
import app.n_zik.android.components.tab.HiddenSongs
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.components.tab.Search
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.PlaylistStateManager
import app.n_zik.android.utils.autosyncLikesKey
import app.n_zik.android.utils.importYTMLikedSongs
import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.enums.PlaylistSwipeAction
import app.n_zik.android.utils.playlistSwipeLeftActionKey
import app.n_zik.android.utils.playlistSwipeRightActionKey
import app.n_zik.innertube.Innertube
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import app.n_zik.android.components.LocalSongRowCachedIds
import app.n_zik.android.components.LocalSongRowDownloads
import app.n_zik.android.components.rememberSongRowCache
import app.n_zik.android.components.rememberSongRowDownloads
import app.n_zik.android.components.rememberSongRowMetadata
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.rememberReorderableLazyListState
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.utils.excludeDislikedSongsKey
import app.n_zik.android.enums.DislikeMode
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon

@UnstableApi
@ExperimentalFoundationApi
@Composable
fun HomeSongs(
    navController: NavController,
    builtInPlaylist: BuiltInPlaylist,
    lazyListState: LazyListState,
    itemSelector: ItemSelector<Song>,
    search: Search,
    buttons: MutableList<Button>,
    itemsOnDisplay: SnapshotStateList<Song>,
    recommendationsOnDisplay: MutableState<Set<String>>,
    matchButton: Button? = null,
    onRecommendationsLoadingChange: (Boolean) -> Unit = {},
    isRecommendationEnabled: Boolean = false,
    onRecommendationLoadFinished: (Int) -> Unit = {},
    refreshKey: Int = 0,
    onMatchClick: (() -> Unit)? = null,
    headerPadding: androidx.compose.ui.unit.Dp = 0.dp,
    visibleHeaderPadding: () -> androidx.compose.ui.unit.Dp = { headerPadding },
    topContentInsetProvider: () -> androidx.compose.ui.unit.Dp = { 0.dp },
    sourceFilter: FilterBy = FilterBy.All,
    includeDeviceSongs: Boolean = false,
) {
    val binder = LocalPlayerServiceBinder.current
    val context = LocalContext.current

    val parentalControlEnabled by rememberPreference( parentalControlEnabledKey, false )
    val maxTopPlaylistItems by rememberPreference( MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10` )
    val maxTopPlaylistItemsCustomValue by rememberPreference( MaxTopPlaylistItemsCustomValueKey, 10 )
    val excludeSongWithDurationLimit by rememberPreference( excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled )
    val showDislikedPlaylist by rememberPreference(excludeDislikedSongsKey, DislikeMode.Enabled)

    val preview = LocalThemePreview.current
    var items by remember(preview) { mutableStateOf(if (preview != null) ThemePreviewDemo.songs else emptyList()) }

    val downloads = rememberSongRowDownloads()
    val playbackScope = rememberCoroutineScope()
    var playbackJob by remember { mutableStateOf<Job?>(null) }

    val songSort = when( builtInPlaylist ) {
        BuiltInPlaylist.Favorites -> Sort( HOME_SONGS_FAVORITES_SORT_BY, HOME_SONGS_FAVORITES_SORT_ORDER, homeSongsFavoritesSortMenuOrderKey, "favs" )
        BuiltInPlaylist.Offline -> Sort( HOME_SONGS_OFFLINE_SORT_BY, HOME_SONGS_OFFLINE_SORT_ORDER, homeSongsCachedSortMenuOrderKey, "off" )
        BuiltInPlaylist.Downloaded -> Sort( HOME_SONGS_DOWNLOADED_SORT_BY, HOME_SONGS_DOWNLOADED_SORT_ORDER, homeSongsDownloadedSortMenuOrderKey, "dl" )
        BuiltInPlaylist.History -> Sort( HOME_SONGS_HISTORY_SORT_BY, HOME_SONGS_HISTORY_SORT_ORDER, homeSongsHistorySortMenuOrderKey, "history" )
        BuiltInPlaylist.Top -> Sort( HOME_SONGS_TOP_SORT_BY, HOME_SONGS_TOP_SORT_ORDER, homeSongsTopSortMenuOrderKey, "top" )
        BuiltInPlaylist.Disliked -> Sort( HOME_SONGS_DISLIKED_SORT_BY, HOME_SONGS_DISLIKED_SORT_ORDER, homeSongsDislikedSortMenuOrderKey, "disliked" )
        else -> Sort( HOME_SONGS_SORT_BY, HOME_SONGS_SORT_ORDER, homeSongsAllSortMenuOrderKey, "all" )
    }
    songSort.onDeviceCriterionAvailable = includeDeviceSongs && sourceFilter != FilterBy.YoutubeLibrary
    val groupByDevice = songSort.sortBy == SongSortBy.OnDevice
    val databaseOrder = if (groupByDevice) SortOrder.Ascending else songSort.sortOrder
    val needsDownloadedIds = builtInPlaylist != BuiltInPlaylist.Downloaded && songSort.sortBy == SongSortBy.Downloaded
    val downloadedIds by remember(needsDownloadedIds, preview, downloads) {
        if (!needsDownloadedIds || preview != null) flowOf(emptySet<String>())
        else snapshotFlow { downloads.completedIds() }
    }.collectAsStateWithLifecycle(emptySet(), context = NzikDispatchers.DATA)

    val positionLock = remember( songSort.sortOrder ) { PositionLock(songSort.sortOrder) }
    val topPlaylists = PeriodSelector( HOME_SONGS_TOP_PLAYLIST_PERIOD, homeSongsTopSortMenuOrderKey, "top" )
    val hiddenSongs = HiddenSongs()

    // Auto-sync YTM liked songs when Favorites tab is displayed
    val doAutoSync by rememberPreference(autosyncLikesKey, false)
    var justSynced by rememberSaveable { mutableStateOf(!doAutoSync) }
    LaunchedEffect(justSynced, doAutoSync, builtInPlaylist) {
        if (builtInPlaylist == BuiltInPlaylist.Favorites && !justSynced && isYouTubeSyncEnabled()) {
            if (importYTMLikedSongs()) justSynced = true
        }
    }

    var isLoading by remember(builtInPlaylist, sourceFilter, includeDeviceSongs) { mutableStateOf(true) }

    LaunchedEffect( itemSelector.isActive ) {
        if( itemSelector.isActive )
            positionLock.isFirstIcon = true
    }
    LaunchedEffect( positionLock.isFirstIcon ) {
        if( !positionLock.isFirstIcon ) {
            itemSelector.isActive = false
        }
    }



    val topLimit = maxTopPlaylistItems.toInt(maxTopPlaylistItemsCustomValue)
    LaunchedEffect( builtInPlaylist, topPlaylists.period, topLimit, excludeSongWithDurationLimit, songSort.sortBy, songSort.sortOrder, hiddenSongs.isFirstIcon, refreshKey, sourceFilter, includeDeviceSongs,
        binder.takeIf { builtInPlaylist == BuiltInPlaylist.Offline },
        downloads.takeIf { builtInPlaylist == BuiltInPlaylist.Downloaded }, downloadedIds ) {
        if (preview != null) {
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true

        homeSongsFlow(
            context = context,
            builtInPlaylist = builtInPlaylist,
            songSort = songSort,
            databaseOrder = databaseOrder,
            excludeHidden = hiddenSongs.isHiddenExcluded(),
            includeDeviceSongs = includeDeviceSongs,
            groupByDevice = groupByDevice,
            binder = binder,
            downloadedIds = downloadedIds,
            completedDownloads = { downloads.completedIds() },
            topFrom = { topPlaylists.period.timeStampInMillis() },
            topLimit = topLimit,
            excludeSongWithDurationLimit = excludeSongWithDurationLimit,
            sourceFilter = sourceFilter,
        )
            .flowOn(NzikDispatchers.DATA)
            .distinctUntilChanged()
            .collect { songs ->
                items = songs
                isLoading = false
            }
    }

    val generation = Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA).value
    val relatedSongsPositions = rememberHomeSongRecommendations(
        generation = generation,
        itemsOnDisplay = itemsOnDisplay,
        recommendationsOnDisplay = recommendationsOnDisplay,
        builtInPlaylist = builtInPlaylist,
        isRecommendationEnabled = isRecommendationEnabled,
        items = items,
        isLoading = isLoading,
        parentalControlEnabled = parentalControlEnabled,
        onRecommendationsLoadingChange = onRecommendationsLoadingChange,
        onRecommendationLoadFinished = onRecommendationLoadFinished,
    )

    var completedSearchQuery by remember { mutableStateOf<String?>(null) }
    var hasCompletedSongProjection by persist("home/streamed-songs/loaded", false)
    val filterScrollAnchor = persist("home/streamed-songs/filter-scroll", HomeFilterScrollAnchor()).value
    val recommendationIds = remember(relatedSongsPositions) { relatedSongsPositions.keys.map(Song::id) }
    val storedRecommendations by rememberSongRowMetadata(recommendationIds)
    val displayRecommendations = remember(relatedSongsPositions, storedRecommendations) {
        relatedSongsPositions.mapKeys { (song, _) -> resolveSongDisplayMetadata(song, storedRecommendations[song.id]) }
    }
    val baseInput = HomeSongsBaseInput(
        items = items,
        recommendationsEnabled = isRecommendationEnabled,
        recommendations = displayRecommendations,
        parentalControlEnabled = parentalControlEnabled,
        deviceSortOrder = songSort.sortOrder.takeIf { groupByDevice },
    )
    var baseSongs by remember { mutableStateOf(emptyList<Song>()) }
    var baseRecommendationIds by remember { mutableStateOf(emptySet<String>()) }
    var baseReady by remember(baseInput, isLoading, generation) { mutableStateOf(false) }
    LaunchedEffect(baseInput, isLoading, generation) {
        if (isLoading) return@LaunchedEffect
        val projected = projectHomeSongsBase(baseInput)
        if (generation != Innertube.browseSessionGeneration.value) return@LaunchedEffect
        baseSongs = projected
        baseRecommendationIds = if (baseInput.recommendationsEnabled) {
            smartShuffleRecommendationIds(baseInput.items, baseInput.recommendations)
        } else emptySet()
        baseReady = true
    }
    val query = search.filterQuery
    LaunchedEffect(baseReady, baseSongs, baseRecommendationIds, query, generation) {
        if (!baseReady) return@LaunchedEffect
        val candidates = baseSongs
        val newItems = searchHomeSongs(candidates, query)
        if (generation != Innertube.browseSessionGeneration.value) return@LaunchedEffect
        val visibleIds = if (baseRecommendationIds.isEmpty()) emptySet() else {
            newItems.mapNotNullTo(HashSet<String>()) { it.id.takeIf(baseRecommendationIds::contains) }
        }
        if (itemsOnDisplay != newItems) {
            val index = lazyListState.firstVisibleItemIndex
            filterScrollAnchor.update(
                itemsOnDisplay.isNotEmpty(), newItems, Song::id,
                index, lazyListState.firstVisibleItemScrollOffset,
                lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.key,
                lazyListState::requestScrollToItem,
            )
        }
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            if (itemsOnDisplay != newItems) {
                itemsOnDisplay.clear()
                itemsOnDisplay.addAll(newItems)
            }
            recommendationsOnDisplay.value = visibleIds
            completedSearchQuery = query
            hasCompletedSongProjection = true
        }
    }

    val hasUnmatchedSongs by remember {
        derivedStateOf {
            itemsOnDisplay.any { (it.id.length != 11 || (it.durationText == "00:00" && it.totalPlayTimeMs == 1L)) && !it.id.startsWith( LOCAL_KEY_PREFIX ) }
        }
    }

    val localMatchButton = remember {
        object : MenuIcon,
            Descriptive {
            override val iconId: Int = R.drawable.alert
            override val messageId: Int = R.string.song_matching_action_open
            @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
            override fun onShortClick() { onMatchClick?.invoke() }
        }
    }



    val hapticFeedback = LocalHapticFeedback.current
    val reorderableLazyListState = rememberReorderableLazyListState(
        lazyListState = lazyListState
    ) { from, to ->
        val fromIndex = itemsOnDisplay.indexOfFirst { it.id == from.key }
        val toIndex = itemsOnDisplay.indexOfFirst { it.id == to.key }

        if (fromIndex != -1 && toIndex != -1) {
            val movedSong = itemsOnDisplay.removeAt(fromIndex)
            itemsOnDisplay.add(toIndex, movedSong)
        }
    }

    val showNoItems by remember {
        derivedStateOf {
            !isLoading && itemsOnDisplay.isEmpty() && (items.isEmpty() || search.filterQuery.isNotEmpty())
        }
    }

    val forceShimmer = forceLoadingShimmerPreview()
    val resultsPending = !baseReady || completedSearchQuery != search.filterQuery
    val showInitialSongPlaceholders = !hasCompletedSongProjection && itemsOnDisplay.isEmpty()
    SearchEmptyFeedback(
        query = search.filterQuery,
        empty = showNoItems,
        loading = resultsPending || forceShimmer,
    )

    val songIds = remember(baseSongs) { baseSongs.map(Song::id) }
    val artistCredits by rememberSongRowArtistCredits(songIds)
    val cachedSongIds by rememberSongRowCache(songIds, refreshKey)
    val showPlaylistIndicator by rememberPreference(playlistindicatorKey, false)
    val playlistStatesMap by remember(songIds, preview, showPlaylistIndicator) {
        if (preview != null || !showPlaylistIndicator) flowOf(emptyMap())
        else PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    // Hoisted swipe action preferences
    val playlistSwipeLeftAction by rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
    val playlistSwipeRightAction by rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)

    Box(modifier = Modifier.fillMaxSize()) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalSongRowDownloads provides downloads,
            LocalSongRowCachedIds provides cachedSongIds,
        ) {
            LazyColumn(
                state = if (showInitialSongPlaceholders) rememberLazyListState() else lazyListState,
                userScrollEnabled = !isLoading || itemsOnDisplay.isNotEmpty(),
                contentPadding = rememberPageChromeContentPadding(
                    topInsetProvider = topContentInsetProvider,
                    base = PaddingValues(bottom = Dimensions.bottomSpacer),
                    extraTopProvider = visibleHeaderPadding,
                ),
                modifier = Modifier
                    .background(colorPalette().background0)
                    .fillMaxSize()
            ) {

                if (showInitialSongPlaceholders) {
                    initialHomeSongPlaceholders()
                }
                itemsIndexed(
                    items = itemsOnDisplay.toList(),
                    key = { _, song -> song.id }
                ) { index, song ->
                    if (forceShimmer) {
                        HomeSongRowPlaceholder(song)
                        return@itemsIndexed
                    }
                    HomeSongListRow(
                        song = song,
                        index = index,
                        reorderableLazyListState = reorderableLazyListState,
                        builtInPlaylist = builtInPlaylist,
                        sortBy = { songSort.sortBy },
                        showUnmatchedWarning = { preview == null && song.isUnmatched },
                        canReorder = {
                            builtInPlaylist != BuiltInPlaylist.Top && !positionLock.isLocked() &&
                                songSort.sortBy == SongSortBy.Custom && songSort.sortOrder == SortOrder.Ascending
                        },
                        hapticFeedback = hapticFeedback,
                        onReorderFinished = {
                            val currentItems = itemsOnDisplay.toList()
                            Database.asyncTransaction {
                                currentItems.forEachIndexed { index, song ->
                                    songTable.updatePosition(song.id, index)
                                }
                            }
                        },
                        source = builtInPlaylist,
                        isRecommended = { song.id in recommendationsOnDisplay.value },
                        downloads = downloads,
                        isCached = { song.id in cachedSongIds },
                        playlistSwipeLeftAction = playlistSwipeLeftAction,
                        playlistSwipeRightAction = playlistSwipeRightAction,
                        itemSelector = itemSelector,
                        navController = navController,
                        artistCredits = { artistCredits[song.id].orEmpty() },
                        inPlaylist = { playlistStatesMap[song.id] == true },
                        onPlayNext = { mediaItem ->
                            if (song.isUnmatched) Toaster.w(R.string.player_matching_required_message)
                            else binder?.player.playNextFromSwipe(mediaItem)
                        },
                        onDownload = { mediaItem -> startPlaylistRowDownload(context, mediaItem) },
                        onEnqueue = { mediaItem ->
                            if (song.isUnmatched) Toaster.w(R.string.player_matching_required_message)
                            else binder?.player?.enqueueFromSwipe(mediaItem)
                        },
                        onClick = {
                            search.hideIfEmpty()
                            if (preview == null && song.isUnmatched) {
                                Toaster.w(R.string.player_matching_required_message)
                            } else {
                                val playerBinder = binder
                                if (playerBinder != null) {
                                    val targets = itemSelector.actionTargets(
                                        itemsOnDisplay.toList(), Song::id, Song::id, selectionOrder = true,
                                    )
                                    if (itemSelector.isActive && targets.none { it.id == song.id }) return@HomeSongListRow
                                    val source = builtInPlaylist
                                    val recommendationIds = recommendationsOnDisplay.value
                                    playbackJob?.cancel()
                                    playbackJob = playbackScope.launch {
                                        val mediaItems = withContext(NzikDispatchers.MEDIA) {
                                            targets.filter { (includeDeviceSongs || !it.isLocal) && !it.isUnmatched }.map {
                                                it.homePlaybackItem(source, recommendationIds)
                                            }
                                        }
                                        val startIndex = mediaItems.indexOfFirst { it.mediaId == song.id }
                                        if (startIndex >= 0) {
                                            playerBinder.stopRadio()
                                            playerBinder.player.forcePlayAtIndex(mediaItems, startIndex)
                                        }
                                    }
                                }
                            }
                        },
                    )
                }
            }

        }

        if (showNoItems && !showInitialSongPlaceholders) {
            Box(
                modifier = Modifier.fillMaxSize().padding(rememberPageChromeContentPadding(topInsetProvider = topContentInsetProvider, base = PaddingValues(top = visibleHeaderPadding(), bottom = Dimensions.bottomSpacer))),
                contentAlignment = Alignment.Center
            ) {
                if (search.filterQuery.isBlank()) SearchNoResults(text = stringResource(R.string.common_empty_items))
            }
        }
    }
}

internal fun Song.homePlaybackItem(source: BuiltInPlaylist, recommendations: Set<String>) =
    homePlaybackItem(source, id in recommendations)

internal fun Song.homePlaybackItem(source: BuiltInPlaylist, recommended: Boolean) =
    asMediaItem.asSmartShuffleRecommendation(recommended).let { item ->
        when (source) {
            BuiltInPlaylist.Favorites -> item.withHistorySource("favorites", null, null)
            BuiltInPlaylist.All -> item.fromSurface(PlaybackSurface.Songs)
            BuiltInPlaylist.Top -> item.fromSurface(PlaybackSurface.Top)
            BuiltInPlaylist.Downloaded -> item.fromSurface(PlaybackSurface.Downloads)
            BuiltInPlaylist.History -> item.fromSurface(PlaybackSurface.History)
            BuiltInPlaylist.Offline -> item.fromSurface(PlaybackSurface.Cached)
            BuiltInPlaylist.OnDevice -> item.fromSurface(PlaybackSurface.Device)
            BuiltInPlaylist.Disliked -> item.fromSurface(PlaybackSurface.Disliked)
        }
    }
