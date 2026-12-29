package app.n_zik.android.feature.home.screen.ondevice

import java.io.IOException
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.configuration.isAtLeastAndroid13
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.device.PathUtils
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.ondevice.getProfileLocalSongs
import app.n_zik.android.data.ondevice.localSongRefreshRequests
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.Preference.HOME_ON_DEVICE_SONGS_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ON_DEVICE_SONGS_SORT_ORDER
import app.n_zik.android.data.settings.defaultFolderKey
import app.n_zik.android.data.settings.homeSongsOnDeviceSortMenuOrderKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.playlistindicatorKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.rowLikeState
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.design.pullrefresh.AppPullToRefreshBox
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.home.screen.grid.HomeFilterScrollAnchor
import app.n_zik.android.feature.home.screen.songs.searchHomeSongs
import app.n_zik.android.feature.library.options.OnDeviceSongSortBy
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.launchMobileCollectionPlayback
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal

@UnstableApi
@ExperimentalFoundationApi
@OptIn(FlowPreview::class)
@Composable
fun OnDeviceSong(
    navController: NavController,
    lazyGridState: LazyGridState,
    itemSelector: ItemSelector<Song>,
    search: Search,
    itemsOnDisplay: SnapshotStateList<Song>,
    itemSize: ItemSize,
    headerPadding: Dp = 0.dp,
    topContentInsetProvider: () -> Dp = { 0.dp },
    visibleHeaderPadding: () -> Dp = { headerPadding },
) {
    val context = LocalContext.current
    val forceShimmer = forceLoadingShimmerPreview()
    val binder = LocalPlayerServiceBinder.current
    val profile = getActiveProfile(context)
    val lifecycleOwner = LocalLifecycleOwner.current

    val parentalControlEnabled by rememberPreference( parentalControlEnabledKey, false )
    val showFolder4LocalSongs by rememberPreference( showFoldersOnDeviceKey, true )
    val startFolder by rememberPreference(defaultFolderKey, "/")
    val latestStartFolder by rememberUpdatedState(startFolder)

    val songsState = remember(profile) {
        mutableStateOf(emptyMap<Song, String>(), referentialEqualityPolicy())
    }
    val pendingRefreshState = remember(profile) { mutableStateOf<Long?>(null) }

    val permission = rememberSaveable {
        if( isAtLeastAndroid13 ) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val grantedState = remember { mutableStateOf(
        ContextCompat.checkSelfPermission( context, permission ) == PackageManager.PERMISSION_GRANTED
    ) }
    var isPermissionGranted by grantedState

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        isPermissionGranted = it
        PermissionUsageJournal.record(context, PermissionFeature.LOCAL_LIBRARY, JournalPermission.MEDIA_AUDIO,
            if (it) PermissionEventKind.GRANTED else PermissionEventKind.DENIED)
    }

    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isPermissionGranted = ContextCompat.checkSelfPermission( context, permission ) == PackageManager.PERMISSION_GRANTED
    }

    val odSort = Sort( HOME_ON_DEVICE_SONGS_SORT_BY, HOME_ON_DEVICE_SONGS_SORT_ORDER, homeSongsOnDeviceSortMenuOrderKey, "dev")

    val query = search.filterQuery
    val projectionScope = OnDeviceSongsProjectionScope(
        profile, odSort.sortBy, odSort.sortOrder, showFolder4LocalSongs, startFolder, parentalControlEnabled,
    )
    val storedSongs by key(profile) {
        remember {
            Database.songTable.allOnDevice().map { songs -> songs.associateBy(Song::id) }
        }.collectAsStateWithLifecycle<Map<String, Song>?>(null, context = NzikDispatchers.DATA)
    }
    val storedTitlesReady = !parentalControlEnabled || storedSongs != null
    val lastProjection = persist<OnDeviceSongsProjection>("home/device-songs/last-projection")
    val cachedProjection = remember(projectionScope, isPermissionGranted) {
        lastProjection.value?.takeIf {
            it.canRestore(projectionScope, localSongRefreshRequests.current(profile), query, isPermissionGranted)
        }
    }
    val folderState = remember(profile, isPermissionGranted) {
        mutableStateOf(cachedProjection?.path)
    }
    val currentPath = folderState.value.orEmpty()
    val restoredProjection = remember(cachedProjection, storedTitlesReady) {
        cachedProjection?.takeIf { it.canRestoreSongs(storedSongs) }
    }
    val displayedState = remember(projectionScope, isPermissionGranted, storedTitlesReady) {
        mutableStateOf(restoredProjection)
    }
    val displayed by displayedState
    LaunchedEffect(restoredProjection, isPermissionGranted, parentalControlEnabled) {
        if (!isPermissionGranted) lastProjection.value = null
        val restoredSongs = restoredProjection?.songs ?: emptyList<Song>().takeIf { parentalControlEnabled }
        restoredSongs?.let { itemsOnDisplay.replaceDeviceSongs(it) }
    }

    val readyState = remember(profile, isPermissionGranted, odSort.sortBy, odSort.sortOrder) { mutableStateOf(false) }
    val revisionState = remember(profile, isPermissionGranted, odSort.sortBy, odSort.sortOrder) {
        mutableStateOf<Long?>(null)
    }
    val scanState = DeviceSongScan(grantedState, songsState, folderState, pendingRefreshState, readyState, revisionState)
    LaunchedEffect(lifecycleOwner, profile, isPermissionGranted, odSort.sortBy, odSort.sortOrder) {
        scanState.observeSongs(lifecycleOwner, context, profile, odSort, itemSelector) { latestStartFolder }
    }
    val songsOnDevice by songsState
    val searchDataReady by readyState
    val scanRevision by revisionState
    val songEntries by remember(profile) {
        derivedStateOf { songsOnDevice.entries.toList() }
    }
    val baseSongsState = remember(profile) { mutableStateOf(emptyList<Song>()) }
    var baseSongs by baseSongsState
    val baseReadyState = remember(songEntries, storedSongs, currentPath, projectionScope, isPermissionGranted, searchDataReady, scanRevision) {
        mutableStateOf(false)
    }
    var baseReady by baseReadyState
    LaunchedEffect(songEntries, storedSongs, currentPath, projectionScope, isPermissionGranted, searchDataReady, scanRevision) {
        scanState.prepareDeviceSongs({ songEntries }, { storedSongs }, currentPath, projectionScope) {
            baseSongs = it
            baseReady = true
        }
    }
    val displayedSongs = displayed?.songs.orEmpty()
    val filterScrollAnchor = persist("home/device-songs/filter-scroll", HomeFilterScrollAnchor()).value
    LaunchedEffect(baseReady, baseSongs, query, currentPath, projectionScope, isPermissionGranted, scanRevision) {
        scanState.publishSearch(
            baseReadyState, baseSongsState, query, currentPath, projectionScope, search, displayedState,
            displayedSongs, lazyGridState, filterScrollAnchor, lastProjection, itemsOnDisplay,
        )
    }
    val folders = displayed?.folders.orEmpty()
    val displayedPath = displayed?.path ?: currentPath
    val initialScanPending = isPermissionGranted && displayed == null
    DeviceSearchFeedback(query, currentPath, displayedSongs, folders, displayedState, grantedState)
    LaunchedEffect(Unit) {
        if (!isPermissionGranted) requestDevicePermission(context) { permissionLauncher.launch(permission) }
    }

    val songIds = remember(baseSongs, restoredProjection) {
        baseSongs.ifEmpty { restoredProjection?.songs.orEmpty() }.map(Song::id)
    }
    val showPlaylistIndicator by rememberPreference(playlistindicatorKey, false)
    val playlistStatesMap by remember(songIds, showPlaylistIndicator) {
        if (showPlaylistIndicator) PlaylistStateManager.getPlaylistStates(songIds) else flowOf(emptyMap())
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val playbackScope = rememberCoroutineScope()
    val currentBinder by rememberUpdatedState(binder)

    val pagePadding = rememberPageChromeContentPadding(
        topInsetProvider = topContentInsetProvider,
        base = PaddingValues(bottom = Dimensions.bottomSpacer),
        extraTopProvider = visibleHeaderPadding,
    )
    if (!isPermissionGranted) {
        OnDevicePermissionDenied(modifier = Modifier.padding(pagePadding)) {
            openDeviceSettings(context) { settingsLauncher.launch(it) }
        }
        return
    }

    AppPullToRefreshBox(
        isRefreshing = scanState.pendingRefreshRevision != null,
        onRefresh = {
            if (isPermissionGranted) {
                scanState.pendingRefreshRevision = localSongRefreshRequests.request(profile)
            }
        },
        modifier = Modifier.fillMaxSize()
    ) {
        val playlistSwipeLeftAction by rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
        val playlistSwipeRightAction by rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)

        val rowFade = rememberShimmerRows(initialScanPending, count = 0)
        LazyVerticalGrid(
            columns = itemSize.columns,
            state = lazyGridState,
            userScrollEnabled = displayed?.hasDeviceSongs == true,
            contentPadding = pagePadding,
            modifier = Modifier.fillMaxSize()
        ) {
            deviceFolders(
                { showFolder4LocalSongs }, displayedState, initialScanPending, displayedPath, folders,
                rowFade, forceShimmer, itemSize, search, displayedSongs,
            ) { scanState.selectedFolder = it }

            items(
                items = displayedSongs,
                key = { song -> song.id },
                contentType = { "song" },
            ) { song ->
                if (forceShimmer) {
                    SongItemPlaceholder(title = song.cleanTitle(), artist = song.cleanArtistsText(), onDevice = true, display = itemSize.display)
                    return@items
                }
                val mediaItem = remember(song) { song.asMediaItem.fromSurface(PlaybackSurface.Device) }

                Box(rowFade.modifier(0).animateItem(fadeInSpec = null)) {
                    SwipeablePlaylistItem(
                        mediaItem = mediaItem,
                        onPlayNext = { binder?.player.playNextFromSwipe( mediaItem ) },
                        onEnqueue = {
                            binder?.player?.enqueueFromSwipe(mediaItem)
                        },
                        downloadStateParam = Download.STATE_STOPPED,
                        downloadedStateMediaParam = DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED,
                        swipeLeftActionParam = playlistSwipeLeftAction,
                        swipeRightActionParam = playlistSwipeRightAction
                    ) {
                        SongItem(
                            song = song,
                            display = itemSize.display,
                            sourceMediaItem = { mediaItem },
                            isLiked = song.rowLikeState(),
                            observeLikeState = false,
                            observeStoredMetadata = false,
                            inPlaylist = playlistStatesMap[song.id] == true,
                            itemSelector = itemSelector,
                            navController = navController,
                            onClick = {
                                playDeviceSelection(
                                    search, song, itemSelector, displayedSongs, playbackScope, context,
                                ) { currentBinder }
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun SnapshotStateList<Song>.replaceDeviceSongs(songs: List<Song>) {
    if (this != songs) Snapshot.withMutableSnapshot {
        clear()
        addAll(songs)
    }
}

private class DeviceSongScan(
    granted: MutableState<Boolean>,
    songs: MutableState<Map<Song, String>>,
    folder: MutableState<String?>,
    pending: MutableState<Long?>,
    ready: MutableState<Boolean>,
    revision: MutableState<Long?>,
) {
    var isPermissionGranted by granted
    var songsOnDevice by songs
    var selectedFolder by folder
    var pendingRefreshRevision by pending
    var searchDataReady by ready
    var scanRevision by revision
}

@OptIn(FlowPreview::class)
private suspend fun DeviceSongScan.observeSongs(
    lifecycleOwner: LifecycleOwner,
    context: Context,
    profile: String,
    odSort: Sort<OnDeviceSongSortBy>,
    itemSelector: ItemSelector<Song>,
    latestStartFolder: () -> String,
) {
    if (!isPermissionGranted) return

    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        localSongRefreshRequests.forProfile(profile).collectLatest { revision ->
            try {
                context.getProfileLocalSongs(odSort.sortBy, odSort.sortOrder, profile)
                    .collect { songs ->
                        PermissionUsageJournal.record(context, PermissionFeature.LOCAL_LIBRARY, JournalPermission.MEDIA_AUDIO, PermissionEventKind.USED)
                        if (itemSelector.isNotEmpty()) {
                            val eligibleIds = songs.keys.mapTo(HashSet()) { it.id }
                            itemSelector.removeAll { it.id !in eligibleIds }
                        }
                        Snapshot.withMutableSnapshot {
                            if (songs.isNotEmpty() || selectedFolder != null) {
                                selectedFolder = PathUtils.resolveFolder(songs.values, selectedFolder, latestStartFolder())
                            }
                            songsOnDevice = songs
                            scanRevision = revision
                            searchDataReady = true
                        }
                    }
            } catch (error: SecurityException) {
                Timber.tag("OnDeviceSongs").w(error, "Media access changed during scan")
                isPermissionGranted = false
                itemSelector.clear()
            } catch (error: Exception) {
                if (error !is IOException && error !is IllegalArgumentException && error !is SQLiteException) throw error
                Timber.tag("OnDeviceSongs").w(error, "Could not scan on-device music")
                searchDataReady = true
            } finally {
                if (pendingRefreshRevision?.let { revision >= it } == true) {
                    pendingRefreshRevision = null
                }
            }
        }
    }
}

private suspend fun DeviceSongScan.prepareDeviceSongs(
    songEntries: () -> List<Map.Entry<Song, String>>,
    storedSongs: () -> Map<String, Song>?,
    currentPath: String,
    projectionScope: OnDeviceSongsProjectionScope,
    publish: (List<Song>) -> Unit,
) {
    if (isPermissionGranted && !searchDataReady) return
    val entries = songEntries()
    val stored = storedSongs()
    val result = if (!isPermissionGranted) emptyList() else withContext(NzikDispatchers.DATA) {
        projectOnDeviceSongs(entries, stored, currentPath, projectionScope)
    } ?: return
    publish(result)
}

private suspend fun DeviceSongScan.publishSearch(
    baseReady: State<Boolean>,
    baseSongs: State<List<Song>>,
    query: String,
    currentPath: String,
    projectionScope: OnDeviceSongsProjectionScope,
    search: Search,
    displayedState: MutableState<OnDeviceSongsProjection?>,
    displayedSongs: List<Song>,
    lazyGridState: LazyGridState,
    filterScrollAnchor: HomeFilterScrollAnchor,
    lastProjection: MutableState<OnDeviceSongsProjection?>,
    itemsOnDisplay: SnapshotStateList<Song>,
) {
    var displayed by displayedState
    if (!baseReady.value || !isPermissionGranted || (scanRevision == null && displayed?.revision != null)) return
    val scan = songsOnDevice
    val revision = scanRevision
    val candidates = baseSongs.value
    val visibleSongs = searchHomeSongs(candidates, query)
    currentCoroutineContext().ensureActive()
    if (!isPermissionGranted || scan !== songsOnDevice || revision != scanRevision ||
        currentPath != selectedFolder.orEmpty() || query != search.filterQuery
    ) return
    val projection = OnDeviceSongsProjection(
        scope = projectionScope,
        revision = revision,
        query = query,
        path = currentPath,
        hasDeviceSongs = scan.isNotEmpty(),
        folders = projectionScope.matchingFolders(scan.values, currentPath, query),
        songs = visibleSongs,
    )
    updateDeviceScroll(projection, displayedSongs, displayedState, lazyGridState, filterScrollAnchor)
    Snapshot.withMutableSnapshot {
        displayed = projection
        if (projection.revision != null) lastProjection.value = projection
        if (itemsOnDisplay != visibleSongs) {
            itemsOnDisplay.clear()
            itemsOnDisplay.addAll(visibleSongs)
        }
    }
}

private fun updateDeviceScroll(
    projection: OnDeviceSongsProjection,
    displayedSongs: List<Song>,
    displayedState: State<OnDeviceSongsProjection?>,
    lazyGridState: LazyGridState,
    filterScrollAnchor: HomeFilterScrollAnchor,
) {
    val displayed by displayedState
    val visibleSongs = projection.songs
    if (displayedSongs != visibleSongs || displayed?.folders != projection.folders) {
        val leadingKeys = projection.leadingKeys()
        val index = lazyGridState.firstVisibleItemIndex
        filterScrollAnchor.update(
            displayedSongs.isNotEmpty() || !displayed?.folders.isNullOrEmpty(), visibleSongs, Song::id,
            index, lazyGridState.firstVisibleItemScrollOffset,
            lazyGridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.key,
            leadingKeys, lazyGridState::requestScrollToItem,
        )
    }
}

@Composable
private fun DeviceSearchFeedback(
    query: String,
    currentPath: String,
    displayedSongs: List<Song>,
    folders: List<String>,
    displayedState: State<OnDeviceSongsProjection?>,
    grantedState: State<Boolean>,
) {
    val isPermissionGranted by grantedState
    val displayed by displayedState
    SearchEmptyFeedback(
        query = query,
        empty = displayedSongs.isEmpty() && folders.isEmpty(),
        loading = !isPermissionGranted || displayed?.query != query || displayed?.path != currentPath
    )
}

private fun openDeviceSettings(context: Context, launch: (Intent) -> Unit) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        launch(intent)
    } catch (e: Exception) {
        Timber.tag("OnDeviceSongs").w(e, "Could not open permission settings")
        Toaster.e(R.string.library_on_device_permission_settings_failed)
    }
}

private fun requestDevicePermission(context: Context, launch: () -> Unit) {
    try {
        PermissionUsageJournal.record(context, PermissionFeature.LOCAL_LIBRARY, JournalPermission.MEDIA_AUDIO, PermissionEventKind.REQUESTED)
        launch()
    } catch (e: Exception) {
        Timber.tag("OnDeviceSongs").w(e, "Could not request media access")
        Toaster.e(R.string.library_on_device_permission_request_failed)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
private fun LazyGridScope.deviceFolders(
    showFolders: () -> Boolean,
    displayedState: State<OnDeviceSongsProjection?>,
    initialScanPending: Boolean,
    displayedPath: String,
    folders: List<String>,
    rowFade: ShimmerRows,
    forceShimmer: Boolean,
    itemSize: ItemSize,
    search: Search,
    displayedSongs: List<Song>,
    selectFolder: (String) -> Unit,
) {
    val displayed by displayedState
    if (showFolders() && (displayed?.hasDeviceSongs == true || initialScanPending)) {
        item("folder_paths", span = { GridItemSpan(maxLineSpan) }, contentType = "path") {
            PathUtils.AddressBar(
                currentPath = displayedPath,
                enabled = !initialScanPending,
                onSpecificAddressClick = { selectFolder(it) }
            )
        }

        items(
            items = folders,
            key = { deviceFolderKey(displayedPath, it) },
            contentType = { "folder" },
        ) {
            Box(rowFade.modifier(0).animateItem(fadeInSpec = null)) {
                FolderItem(it, shimmer = forceShimmer, display = itemSize.display) { selectFolder(PathUtils.childPath(displayedPath, it)) }
            }
        }
    }

    if (initialScanPending) {
        if (showFolders()) {
            items(4, key = { "loading-device-folder:$it" }, contentType = { "loading-folder" }) {
                LazyShimmer(rowFade) { FolderItem(text = null, shimmer = true, display = itemSize.display) }
            }
        } else {
            items(4, key = { "loading-device-song:$it" }, contentType = { "loading-song" }) {
                LazyShimmer(rowFade) { SongItemPlaceholder(onDevice = true, display = itemSize.display) }
            }
        }
    }

    if (displayed != null && displayedSongs.isEmpty() && folders.isEmpty()) {
        item("device-empty", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
            Box(
                modifier = rowFade.modifier(0).fillMaxWidth().padding(vertical = 48.dp),
                contentAlignment = Alignment.Center
            ) {
                if (search.filterQuery.isBlank()) SearchNoResults(text = stringResource(R.string.common_empty_items))
            }
        }
    }
}

@UnstableApi
private fun playDeviceSelection(
    search: Search,
    song: Song,
    itemSelector: ItemSelector<Song>,
    displayedSongs: List<Song>,
    playbackScope: CoroutineScope,
    context: Context,
    currentBinder: () -> PlayerServiceModern.Binder?,
) {
    search.hideIfEmpty()
    if (!song.isLocal || (itemSelector.isActive && !itemSelector.isSelected(song, Song::id))) return
    val targets = itemSelector.capturePlaybackTargets(displayedSongs, Song::id)
    playbackScope.launchMobileCollectionPlayback(
        context, currentBinder, song.asMediaItem.fromSurface(PlaybackSurface.Device),
    ) {
        targets().filter(Song::isLocal).map { it.asMediaItem.fromSurface(PlaybackSurface.Device) }
    }
}
