package app.n_zik.android.feature.home.screen.songs

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import sh.calvin.reorderable.rememberReorderableLazyGridState
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.tabs.collection.HiddenSongs
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.database.writes.updatePositions
import app.n_zik.android.data.downloads.startPlaylistRowDownload
import app.n_zik.android.data.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.data.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.data.settings.Preference.HOME_SONGS_DISLIKED_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_SONGS_DISLIKED_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_SONGS_DOWNLOADED_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_SONGS_DOWNLOADED_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_SONGS_FAVORITES_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_SONGS_FAVORITES_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_SONGS_HISTORY_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_SONGS_HISTORY_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_SONGS_OFFLINE_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_SONGS_OFFLINE_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_SONGS_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_SONGS_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_SONGS_TOP_PLAYLIST_PERIOD
import app.n_zik.android.data.settings.Preference.HOME_SONGS_TOP_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_SONGS_TOP_SORT_ORDER
import app.n_zik.android.data.settings.autosyncLikesKey
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.homeSongsAllSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsCachedSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsDislikedSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsDownloadedSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsFavoritesSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsTopSortMenuOrderKey
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.playlistindicatorKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.sync.importYTMLikedSongs
import app.n_zik.android.data.sync.isYouTubeSyncEnabled
import app.n_zik.android.design.items.LocalSongRowCachedIds
import app.n_zik.android.design.items.LocalSongRowDownloads
import app.n_zik.android.design.items.SongRowDownloads
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.items.rememberSongRowCache
import app.n_zik.android.design.items.rememberSongRowDownloads
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.theme.appearanceBackground
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.home.screen.grid.HomeFilterScrollAnchor
import app.n_zik.android.feature.home.screen.songs.recommendations.rememberHomeSongRecommendations
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.feature.library.options.MaxTopPlaylistItems
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.feature.library.playlists.components.PositionLock
import app.n_zik.android.feature.library.songs.components.PeriodSelector
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.launchMobileCollectionPlayback
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.playback.utils.smartShuffleRecommendationIds
import app.n_zik.innertube.Innertube

@Composable
private fun homeSongSort(builtInPlaylist: BuiltInPlaylist): Sort<SongSortBy> = when (builtInPlaylist) {
    BuiltInPlaylist.Favorites -> Sort(HOME_SONGS_FAVORITES_SORT_BY, HOME_SONGS_FAVORITES_SORT_ORDER, homeSongsFavoritesSortMenuOrderKey, "favs")
    BuiltInPlaylist.Offline -> Sort(HOME_SONGS_OFFLINE_SORT_BY, HOME_SONGS_OFFLINE_SORT_ORDER, homeSongsCachedSortMenuOrderKey, "off")
    BuiltInPlaylist.Downloaded -> Sort(HOME_SONGS_DOWNLOADED_SORT_BY, HOME_SONGS_DOWNLOADED_SORT_ORDER, homeSongsDownloadedSortMenuOrderKey, "dl")
    BuiltInPlaylist.History -> Sort(HOME_SONGS_HISTORY_SORT_BY, HOME_SONGS_HISTORY_SORT_ORDER, homeSongsHistorySortMenuOrderKey, "history")
    BuiltInPlaylist.Top -> Sort(HOME_SONGS_TOP_SORT_BY, HOME_SONGS_TOP_SORT_ORDER, homeSongsTopSortMenuOrderKey, "top")
    BuiltInPlaylist.Disliked -> Sort(HOME_SONGS_DISLIKED_SORT_BY, HOME_SONGS_DISLIKED_SORT_ORDER, homeSongsDislikedSortMenuOrderKey, "disliked")
    else -> Sort(HOME_SONGS_SORT_BY, HOME_SONGS_SORT_ORDER, homeSongsAllSortMenuOrderKey, "all")
}

@UnstableApi
@ExperimentalFoundationApi
@Composable
fun HomeSongs(
    navController: NavController,
    builtInPlaylist: BuiltInPlaylist,
    lazyGridState: LazyGridState,
    itemSize: ItemSize,
    itemSelector: ItemSelector<Song>,
    search: Search,
    itemsOnDisplay: SnapshotStateList<Song>,
    recommendationsOnDisplay: MutableState<Set<String>>,
    onRecommendationsLoadingChange: (Boolean) -> Unit = {},
    isRecommendationEnabled: Boolean = false,
    onRecommendationLoadFinished: (Int) -> Unit = {},
    refreshKey: Int = 0,
    headerPadding: Dp = 0.dp,
    visibleHeaderPadding: () -> Dp = { headerPadding },
    topContentInsetProvider: () -> Dp = { 0.dp },
    sourceFilter: FilterBy = FilterBy.All,
    includeDeviceSongs: Boolean = false,
) {
    val binder = LocalPlayerServiceBinder.current
    val context = LocalContext.current

    val parentalControlEnabled by rememberPreference( parentalControlEnabledKey, false )
    val preview = LocalThemePreview.current
    val downloads = rememberSongRowDownloads()

    val songSort = homeSongSort(builtInPlaylist)
    songSort.onDeviceCriterionAvailable = includeDeviceSongs && sourceFilter != FilterBy.YoutubeLibrary
    val groupByDevice = songSort.sortBy == SongSortBy.OnDevice
    val positionLock = remember( songSort.sortOrder ) { PositionLock(songSort.sortOrder) }
    SyncHomeFavorites(builtInPlaylist)
    BindSongSelection(itemSelector, positionLock)
    val (items, isLoading) = rememberHomeSongSource(
        builtInPlaylist, sourceFilter, includeDeviceSongs, songSort, downloads, parentalControlEnabled, refreshKey,
    )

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
    val (baseSongs, resultsPending, hasCompletedSongProjection) = rememberHomeSongProjection(
        generation, baseInput, isLoading, lazyGridState, search, itemsOnDisplay, recommendationsOnDisplay,
    )
    val playSong = homeSongPlayback(
        builtInPlaylist, itemSelector, search, itemsOnDisplay, recommendationsOnDisplay, includeDeviceSongs,
    )

    val hapticFeedback = LocalHapticFeedback.current
    val reorderableLazyGridState = rememberReorderableLazyGridState(
        lazyGridState = lazyGridState
    ) { from, to ->
        itemsOnDisplay.moveHomeSong(from.key, to.key)
    }

    val showNoItems by rememberHomeSongEmptyState(isLoading, items, search, itemsOnDisplay)

    val forceShimmer = forceLoadingShimmerPreview()
    val showInitialSongPlaceholders = !hasCompletedSongProjection && itemsOnDisplay.isEmpty()
    val loadingTransition = rememberShimmerTransition(showInitialSongPlaceholders)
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

    val playlistSwipeLeftAction by rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
    val playlistSwipeRightAction by rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)

    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalSongRowDownloads provides downloads,
            LocalSongRowCachedIds provides cachedSongIds,
        ) {
            val songPadding = rememberPageChromeContentPadding(
                topInsetProvider = topContentInsetProvider,
                base = PaddingValues(bottom = Dimensions.bottomSpacer),
                extraTopProvider = visibleHeaderPadding,
            )
            LazyVerticalGrid(
                columns = itemSize.columns,
                state = lazyGridState,
                userScrollEnabled = !isLoading || itemsOnDisplay.isNotEmpty(),
                contentPadding = songPadding,
                modifier = Modifier.then(loadingTransition.contentModifier())
                    .appearanceBackground()
                    .fillMaxSize()
            ) {
                itemsIndexed(
                    items = itemsOnDisplay.toList(),
                    key = { _, song -> song.id },
                    contentType = { _, _ -> "song" },
                ) { index, song ->
                    if (forceShimmer) {
                        HomeSongRowPlaceholder(song, itemSize.display)
                        return@itemsIndexed
                    }
                    HomeSongListRow(
                        song = song,
                        display = itemSize.display,
                        index = index,
                        reorderableLazyGridState = reorderableLazyGridState,
                        builtInPlaylist = builtInPlaylist,
                        sortBy = { songSort.sortBy },
                        showUnmatchedWarning = { preview == null && song.isUnmatched },
                        canReorder = { canReorderHomeSongs(builtInPlaylist, songSort, positionLock) },
                        hapticFeedback = hapticFeedback,
                        onReorderFinished = {
                            val currentItems = itemsOnDisplay.toList()
                            Database.asyncTransaction {
                                updatePositions(currentItems) { song, index ->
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
                            song.withMatchedMedia { binder?.player.playNextFromSwipe(mediaItem) }
                        },
                        onDownload = { mediaItem -> startPlaylistRowDownload(context, mediaItem) },
                        onEnqueue = { mediaItem ->
                            song.withMatchedMedia { binder?.player?.enqueueFromSwipe(mediaItem) }
                        },
                        onClick = { playSong(song, index) },
                    )
                }
            }
            loadingTransition.Placeholder {
                LazyVerticalGrid(
                    columns = itemSize.columns,
                    contentPadding = songPadding,
                    userScrollEnabled = false,
                    modifier = Modifier.fillMaxSize(),
                ) { initialHomeSongPlaceholders(itemSize.display) }
            }
        }

        if (showNoItems && !showInitialSongPlaceholders) {
            EmptyHomeSongs(search, topContentInsetProvider, visibleHeaderPadding)
        }
    }
}

@Composable
private fun rememberHomeSongEmptyState(
    isLoading: Boolean,
    items: List<Song>,
    search: Search,
    itemsOnDisplay: SnapshotStateList<Song>,
): State<Boolean> = remember(isLoading, items.isEmpty(), search, itemsOnDisplay) {
    derivedStateOf {
        !isLoading && itemsOnDisplay.isEmpty() && (items.isEmpty() || search.filterQuery.isNotEmpty())
    }
}

private inline fun Song.withMatchedMedia(play: () -> Unit) {
    if (isUnmatched) Toaster.w(R.string.player_matching_required_message)
    else play()
}

@UnstableApi
@Composable
private fun homeSongPlayback(
    builtInPlaylist: BuiltInPlaylist,
    itemSelector: ItemSelector<Song>,
    search: Search,
    itemsOnDisplay: SnapshotStateList<Song>,
    recommendationsOnDisplay: MutableState<Set<String>>,
    includeDeviceSongs: Boolean,
): (Song, Int) -> Unit {
    val binder = LocalPlayerServiceBinder.current
    val context = LocalContext.current
    val preview = LocalThemePreview.current
    val playbackScope = rememberCoroutineScope()
    val currentBinder by rememberUpdatedState(binder)
    return click@{ song, index ->
        search.hideIfEmpty()
        if (preview == null && song.isUnmatched) {
            Toaster.w(R.string.player_matching_required_message)
            return@click
        }
        if (song.isUnmatched || (!includeDeviceSongs && song.isLocal)) return@click
        if (itemSelector.isActive && !itemSelector.isSelected(song, Song::id)) return@click
        val rows = itemsOnDisplay.toList()
        if (rows.getOrNull(index)?.id != song.id) return@click
        val targets = itemSelector.capturePlaybackTargets(rows, Song::id)
        val recommendationIds = recommendationsOnDisplay.value
        playbackScope.launchMobileCollectionPlayback(
            context, { currentBinder }, song.homePlaybackItem(builtInPlaylist, recommendationIds),
        ) {
            targets().playableHomeSongs(includeDeviceSongs, builtInPlaylist, recommendationIds)
        }
    }
}

private fun List<Song>.playableHomeSongs(
    includeDeviceSongs: Boolean,
    source: BuiltInPlaylist,
    recommendationIds: Set<String>,
): List<MediaItem> = filter { (includeDeviceSongs || !it.isLocal) && !it.isUnmatched }
    .map { it.homePlaybackItem(source, recommendationIds) }

private fun canReorderHomeSongs(
    builtInPlaylist: BuiltInPlaylist,
    songSort: Sort<SongSortBy>,
    positionLock: PositionLock,
): Boolean =
    builtInPlaylist != BuiltInPlaylist.Top && !positionLock.isLocked() &&
        songSort.sortBy == SongSortBy.Custom && songSort.sortOrder == SortOrder.Ascending

@Composable
private fun EmptyHomeSongs(
    search: Search,
    topContentInsetProvider: () -> Dp,
    visibleHeaderPadding: () -> Dp,
) {
    val padding = rememberPageChromeContentPadding(
        topInsetProvider = topContentInsetProvider,
        base = PaddingValues(top = visibleHeaderPadding(), bottom = Dimensions.bottomSpacer),
    )
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
        if (search.filterQuery.isBlank()) SearchNoResults(text = stringResource(R.string.common_empty_items))
    }
}

private data class HomeSongSource(val items: List<Song>, val loading: Boolean)

@UnstableApi
@Composable
private fun rememberHomeSongSource(
    builtInPlaylist: BuiltInPlaylist,
    sourceFilter: FilterBy,
    includeDeviceSongs: Boolean,
    songSort: Sort<SongSortBy>,
    downloads: SongRowDownloads,
    parentalControlEnabled: Boolean,
    refreshKey: Int,
): HomeSongSource {
    val binder = LocalPlayerServiceBinder.current
    val context = LocalContext.current
    val maxTopPlaylistItems by rememberPreference( MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10` )
    val maxTopPlaylistItemsCustomValue by rememberPreference( MaxTopPlaylistItemsCustomValueKey, 10 )
    val excludeSongWithDurationLimit by rememberPreference( excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled )

    val preview = LocalThemePreview.current
    var items by remember(preview) { mutableStateOf(if (preview != null) ThemePreviewDemo.songs else emptyList()) }
    val groupByDevice = songSort.sortBy == SongSortBy.OnDevice
    val databaseOrder = if (groupByDevice) SortOrder.Ascending else songSort.sortOrder
    val needsDownloadedIds = builtInPlaylist != BuiltInPlaylist.Downloaded && songSort.sortBy == SongSortBy.Downloaded
    val downloadedIds by remember(needsDownloadedIds, preview, downloads) {
        if (!needsDownloadedIds || preview != null) flowOf(emptySet<String>())
        else snapshotFlow { downloads.completedIds() }
    }.collectAsStateWithLifecycle(emptySet(), context = NzikDispatchers.DATA)

    val topPlaylists = PeriodSelector( HOME_SONGS_TOP_PLAYLIST_PERIOD, homeSongsTopSortMenuOrderKey, "top" )
    val hiddenSongs = HiddenSongs()
    var isLoading by remember(builtInPlaylist, sourceFilter, includeDeviceSongs) { mutableStateOf(true) }
    val topLimit = maxTopPlaylistItems.toInt(maxTopPlaylistItemsCustomValue)
    LaunchedEffect(
        builtInPlaylist, topPlaylists.period, topLimit, parentalControlEnabled,
        excludeSongWithDurationLimit, songSort.sortBy, songSort.sortOrder,
        hiddenSongs.isFirstIcon, refreshKey, sourceFilter, includeDeviceSongs,
        binder.takeIf { builtInPlaylist == BuiltInPlaylist.Offline },
        downloads.takeIf { builtInPlaylist == BuiltInPlaylist.Downloaded }, downloadedIds,
    ) {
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
            parentalControl = parentalControlEnabled,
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
    return HomeSongSource(items, isLoading)
}

@Composable
private fun SyncHomeFavorites(builtInPlaylist: BuiltInPlaylist) {
    val doAutoSync by rememberPreference(autosyncLikesKey, false)
    var justSynced by rememberSaveable { mutableStateOf(!doAutoSync) }
    LaunchedEffect(justSynced, doAutoSync, builtInPlaylist) {
        if (builtInPlaylist == BuiltInPlaylist.Favorites && !justSynced && isYouTubeSyncEnabled()) {
            if (importYTMLikedSongs()) justSynced = true
        }
    }
}

@Composable
private fun BindSongSelection(itemSelector: ItemSelector<Song>, positionLock: PositionLock) {
    LaunchedEffect( itemSelector.isActive ) {
        if( itemSelector.isActive )
            positionLock.isFirstIcon = true
    }
    LaunchedEffect( positionLock.isFirstIcon ) {
        if( !positionLock.isFirstIcon ) {
            itemSelector.isActive = false
        }
    }
}

private data class HomeSongProjection(
    val baseSongs: List<Song>,
    val pending: Boolean,
    val hasCompleted: Boolean,
)

@Composable
private fun rememberHomeSongProjection(
    generation: Long,
    baseInput: HomeSongsBaseInput,
    isLoading: Boolean,
    lazyGridState: LazyGridState,
    search: Search,
    itemsOnDisplay: SnapshotStateList<Song>,
    recommendationsOnDisplay: MutableState<Set<String>>,
): HomeSongProjection {
    var completedSearchQuery by remember { mutableStateOf<String?>(null) }
    var hasCompletedSongProjection by persist("home/streamed-songs/loaded", false)
    val filterScrollAnchor = persist("home/streamed-songs/filter-scroll", HomeFilterScrollAnchor()).value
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
            preserveSongScrollAnchor(lazyGridState, filterScrollAnchor, itemsOnDisplay, newItems)
        }
        Snapshot.withMutableSnapshot {
            if (itemsOnDisplay != newItems) {
                itemsOnDisplay.clear()
                itemsOnDisplay.addAll(newItems)
            }
            recommendationsOnDisplay.value = visibleIds
            completedSearchQuery = query
            hasCompletedSongProjection = true
        }
    }
    return HomeSongProjection(baseSongs, !baseReady || completedSearchQuery != query, hasCompletedSongProjection)
}

private fun preserveSongScrollAnchor(
    lazyGridState: LazyGridState,
    filterScrollAnchor: HomeFilterScrollAnchor,
    itemsOnDisplay: SnapshotStateList<Song>,
    newItems: List<Song>,
) {
    val index = lazyGridState.firstVisibleItemIndex
    filterScrollAnchor.update(
        itemsOnDisplay.isNotEmpty(), newItems, Song::id,
        index, lazyGridState.firstVisibleItemScrollOffset,
        lazyGridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.key,
        scrollTo = lazyGridState::requestScrollToItem,
    )
}
