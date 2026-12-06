package app.n_zik.android.ui.screens.player

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import timber.log.Timber

import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.SongItem
import app.n_zik.android.components.glass.GlassFloatingActions
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.LocalQueueGlassBackdrop
import app.n_zik.android.components.glass.LocalQueueRowBackdrop
import app.n_zik.android.components.glass.QueueGlassRowObjects
import app.n_zik.android.components.glass.glassGlobalIndication
import app.n_zik.android.components.glass.glassQueueListBackdrop
import app.n_zik.android.components.glass.glassQueueListBackground
import app.n_zik.android.components.glass.glassQueueObjectBackdrop
import app.n_zik.android.components.glass.queueContentBackground
import app.n_zik.android.components.glass.queueToolbarBottomInset
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.glass.rememberQueueRowGlassBackdrop
import app.n_zik.android.components.menu.player.playerMenuMediaItem
import app.n_zik.android.components.player.findPlayerQueueWindowIndex
import app.n_zik.android.components.player.playerQueueBulkSongs
import app.n_zik.android.components.player.rememberPlayerQueueArtists
import app.n_zik.android.components.player.rememberPlayerQueueSnapshot
import app.n_zik.android.components.rememberSongRowMetadata
import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.components.search.SearchEmptySpace
import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.components.tab.Search
import app.n_zik.android.components.ui.screens.player.LocalQueueSmartShuffle
import app.n_zik.android.components.ui.screens.player.QueueSelectionCheckbox
import app.n_zik.android.compose.persist.persistList
import app.n_zik.android.compose.persist.persistMap
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.core.database.PlaylistStateManager
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.completedDownloadRequestIds
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.QueueLoopType
import app.n_zik.android.enums.QueueSwipeAction
import app.n_zik.android.enums.QueueType
import app.n_zik.android.listentogether.ListenTogetherGuestGuardPlayer
import app.n_zik.android.listentogether.guestLockedAlpha
import app.n_zik.android.listentogether.listenTogetherGuestLock as roomGuestLock
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.utils.isSmartShuffleRecommendation
import app.n_zik.android.themed.n_zik.component.playlist.PositionLock
import app.n_zik.android.ui.components.SwipeableQueueItem
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.utils.DisposableListener
import app.n_zik.android.utils.autoLoadSongsInQueueKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.currentMediaItemIdAsState
import app.n_zik.android.utils.currentWindow
import app.n_zik.android.utils.enqueue
import app.n_zik.android.utils.isDownloadedSong
import app.n_zik.android.utils.normalizedSongId
import app.n_zik.android.utils.player.reportQueueEdit
import app.n_zik.android.utils.podcastBrowseId
import app.n_zik.android.utils.queueSwipeLeftActionKey
import app.n_zik.android.utils.queueSwipeRightActionKey
import app.n_zik.android.utils.queueTypeKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.rememberQueueScrollPositionKey
import app.n_zik.android.utils.shouldBePlaying
import app.n_zik.android.utils.startPlaylistRowDownload
import app.n_zik.android.utils.windows

@ExperimentalTextApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@UnstableApi
@Composable
fun Queue(
    navController: NavController,
    onDismiss: (QueueLoopType) -> Unit,
    onDiscoverClick: () -> Unit,
    onSearchOpened: () -> Unit = {},
    onDestinationOpened: ((QueueLoopType) -> Unit)? = null,
) {
    val context = LocalContext.current
    val forceShimmer = forceLoadingShimmerPreview()
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val player = preview?.player ?: binder?.player ?: return
    val coroutineScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current

    val rippleIndication = glassGlobalIndication(ripple(bounded = false))

    val serviceGuestLock by roomGuestLock
    val listenTogetherGuestLock = LocalThemePreview.current == null && serviceGuestLock
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)

    Box( Modifier.fillMaxSize() ) {
        var windowsInQueue by remember {
            mutableStateOf(player.currentTimeline.windows)
        }
        var pendingDragOrder by remember { mutableStateOf<List<Timeline.Window>?>(null) }
        var isDragging by remember { mutableStateOf(false) }
        var dragInfo by remember { mutableStateOf<Pair<Int, Int>?>(null) }

        player.DisposableListener {
            object : Player.Listener {
                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    if (!isDragging) {
                        windowsInQueue = timeline.windows
                    }
                }
            }
        }
        var itemsOnDisplay by persistList<Song>( "queue/on_display" )

        val rememberQueueScrollPosition by rememberPreference(rememberQueueScrollPositionKey, true)
        val lazyListState = if (rememberQueueScrollPosition) {
            remember {
                context.persistMap?.getOrPut("queue/scroll_state") { LazyListState() } as? LazyListState ?: LazyListState()
            }
        } else {
            rememberLazyListState(initialFirstVisibleItemIndex = player.currentMediaItemIndex.coerceAtLeast(0))
        }

        val reorderableLazyListState = rememberReorderableLazyListState(
            lazyListState = lazyListState,
        ) { from, to ->
            val fromIndex = windowsInQueue.indexOfFirst { it.uid.toString() == from.key }
            val toIndex = windowsInQueue.indexOfFirst { it.uid.toString() == to.key }

            // Skip the local reorder so a locked guest's drag snaps back.
            if (!listenTogetherGuestLock && fromIndex != -1 && toIndex != -1) {
                windowsInQueue = windowsInQueue.toMutableList().apply {
                    val currentDragInfo = dragInfo
                    dragInfo = if (currentDragInfo == null)
                        fromIndex to toIndex
                    else currentDragInfo.first to toIndex

                    val item = removeAt(fromIndex)
                    add(toIndex, item)
                }
                pendingDragOrder = windowsInQueue
            }
        }

        LaunchedEffect(reorderableLazyListState.isAnyItemDragging) {
            if (reorderableLazyListState.isAnyItemDragging) {
                isDragging = true
                if (preview == null) QueueToolBarState.dragInProgress = true
            } else {
                dragInfo?.let { (from, to) ->
                    if (!listenTogetherGuestLock) player.moveMediaItem(from, to)
                    dragInfo = null
                }
                isDragging = false
                if (preview == null) QueueToolBarState.dragInProgress = false
            }
        }

        val positionLock = remember { PositionLock() }

        val itemSelector = ItemSelector<Any>()
        LaunchedEffect( itemSelector.isActive ) {
            if( itemSelector.isActive )
                positionLock.isFirstIcon = true
        }

        // Restore the previous reorder preference when the guest lock clears.
        var preLockReorderLock by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect( listenTogetherGuestLock ) {
            if ( listenTogetherGuestLock ) {
                if ( preLockReorderLock == null ) preLockReorderLock = positionLock.isFirstIcon
                positionLock.isFirstIcon = true
            } else {
                preLockReorderLock?.let { previous ->
                    positionLock.isFirstIcon = previous
                    preLockReorderLock = null
                }
            }
        }

        val search = Search(lazyListState)
        LaunchedEffect(search.isVisible) {
            if (search.isVisible) onSearchOpened()
        }
        val storedQueueSongIds = remember(windowsInQueue) {
            windowsInQueue.map { it.mediaItem.normalizedSongId }.distinct()
        }
        val storedQueueSongs by rememberSongRowMetadata(storedQueueSongIds)
        val storedQueueArtists = rememberPlayerQueueArtists(if (preview == null) storedQueueSongIds else emptyList())
        val queueSnapshot = rememberPlayerQueueSnapshot(
            windowsInQueue,
            search.filterQuery,
            storedSongs = storedQueueSongs,
            storedArtists = storedQueueArtists,
            unknownArtist = stringResource(R.string.metadata_unknown_artist),
        )
        // Drag order must update synchronously; all metadata conversion/search stays on MEDIA.
        val rowsOnDisplay = if ((isDragging || pendingDragOrder === windowsInQueue) && search.filterQuery.isEmpty()) {
            remember(windowsInQueue, queueSnapshot) {
                windowsInQueue.mapNotNull { queueSnapshot.rowsByUid[it.uid] }
            }
        } else queueSnapshot.rows
        val queueSearchPending = queueSnapshot.source !== windowsInQueue ||
            queueSnapshot.input != search.filterQuery
        fun selectedQueueWindows(): List<Timeline.Window> {
            val candidates = when {
                !itemSelector.isActive || search.filterQuery.isBlank() -> windowsInQueue
                queueSearchPending -> emptyList()
                else -> rowsOnDisplay.map { it.window }
            }
            return itemSelector.actionTargets(candidates, { it }, { it.uid }, selectionOrder = true)
        }
        fun getSongs() = playerQueueBulkSongs(queueSnapshot, selectedQueueWindows(), emptyList())
        fun currentQueueIndex(uid: Any): Int = findPlayerQueueWindowIndex(player.currentTimeline, uid)

        LaunchedEffect(queueSnapshot) {
            itemsOnDisplay = queueSnapshot.songs
        }

        val isAutoFillEnabled by rememberPreference(autoLoadSongsInQueueKey, true)
        val isDiscoverClickable = binder?.service?.nzikRadio?.isRadioActive == true || isAutoFillEnabled
        val smartShuffle = LocalQueueSmartShuffle.current.takeIf { preview == null }
        val downloadsMapState by MyDownloadHelper.downloads.collectAsStateWithLifecycle(
            initialValue = MyDownloadHelper.downloads.value,
            context = NzikDispatchers.DATA,
        )
        val downloadedIds by remember {
            derivedStateOf { downloadsMapState.completedDownloadRequestIds() }
        }
        val actions = QueueActions(
            navController = navController,
            player = player,
            lazyListState = lazyListState,
            coroutineScope = coroutineScope,
            itemSelector = itemSelector,
            search = search,
            positionLock = positionLock,
            smartShuffle = smartShuffle,
            isDiscoverClickable = isDiscoverClickable,
            onDiscoverClick = onDiscoverClick,
            onDismiss = onDismiss,
            onDestinationOpened = onDestinationOpened,
            selectedQueueWindows = ::selectedQueueWindows,
            getSongs = ::getSongs,
            captureExport = {
                val windows = selectedQueueWindows().toList()
                if (queueSnapshot.source !== windowsInQueue || windows.isEmpty()) null
                else suspend { playerQueueBulkSongs(queueSnapshot, windows, emptyList()) }
            },
            locateCurrentWindow = {
                if (queueSearchPending) -1
                else {
                    val currentUid = player.currentWindow?.uid
                    rowsOnDisplay.indexOfFirst { row -> row.window.uid == currentUid }
                }
            },
            selectionResultsReady = !queueSearchPending,
            canSelect = { !forceShimmer && !queueSearchPending && rowsOnDisplay.isNotEmpty() },
            isDownloadCompleted = { it in downloadedIds },
            hasDownload = { it in downloadsMapState },
        )
        val recommendedCount = smartShuffle?.count
            ?: remember(windowsInQueue) { windowsInQueue.count { it.mediaItem.isSmartShuffleRecommendation } }

        val searchVisible = search.isVisible
        SideEffect {
            QueueToolBarState.mediaItemCount = player.mediaItemCount
            QueueToolBarState.recommendationCount = recommendedCount
            QueueToolBarState.smartShuffleLoading = smartShuffle?.loading == true
            if (preview == null) QueueToolBarState.selectionActive = itemSelector.isActive
            QueueToolBarState.buttons = actions.buttons
            QueueToolBarState.queueArrow = actions.closeButton
            QueueToolBarState.onBarClick = actions.onClose
            QueueToolBarState.isVisible = if (searchVisible) 1 else 0
        }

        DisposableEffect( Unit ) {
            onDispose { QueueToolBarState.reset() }
        }

        Box(Modifier.fillMaxSize()) {
            val queueType by rememberPreference( queueTypeKey, QueueType.Modern )
            val backgroundAlpha = if( queueType == QueueType.Modern ) .5f else 1f
            val queueGlassSettings = rememberGlassSettings(GlassScope.Queue)
            val itemBackground = queueContentBackground(
                if (queueType == QueueType.Modern) Color.Transparent else colorPalette().background0,
                queueGlassSettings,
            )
            val queueBackground = colorPalette().background0.copy(alpha = backgroundAlpha)
            val timelineWindows = windowsInQueue
            val placeholderCount = queueSnapshot.initialPlaceholderCount(timelineWindows.size)
            val currentMediaId = if (forceShimmer || placeholderCount > 0)
                player.currentMediaItemIdAsState(player).value else null
            val hasReorderSlot = !positionLock.isLocked()
            val showReorderHandle = hasReorderSlot && search.filterQuery.isEmpty()

            val queueSongIds = queueSnapshot.songIds
            val likeStatesMap by remember(queueSongIds) {
                if (preview != null) flowOf(emptyMap()) else LikeStateManager.getLikeStates(queueSongIds)
            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
            val playlistStatesMap by remember(queueSongIds) {
                if (preview != null) flowOf(emptyMap()) else PlaylistStateManager.getPlaylistStates(queueSongIds)
            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

            val queueSongs = queueSnapshot.songs

            val queueSwipeLeftAction by rememberPreference(queueSwipeLeftActionKey, QueueSwipeAction.RemoveFromQueue)
            val queueSwipeRightAction by rememberPreference(queueSwipeRightActionKey, QueueSwipeAction.PlayNext)

            val downloadStatesMap by remember(queueSongs) {
                derivedStateOf {
                    queueSongs.associate { song ->
                        song.id to if (song.id in downloadedIds) DownloadedStateMedia.DOWNLOADED else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
                    }
                }
            }

            SearchEmptyFeedback(
                query = search.filterQuery,
                empty = rowsOnDisplay.isEmpty(),
                loading = forceShimmer || queueSearchPending,
            )
            CompositionLocalProvider(
                LocalDownloadStatesMap provides downloadStatesMap,
                LocalQueueRowBackdrop provides rememberQueueRowGlassBackdrop(queueBackground, queueGlassSettings),
            ) {
            LazyColumn(
                state = lazyListState,
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = WindowInsets(
                    top = 8.dp,
                    bottom = Dimensions.bottomSpacer + queueToolbarBottomInset(),
                ).asPaddingValues(),
                modifier = Modifier.fillMaxSize()
                                   .glassQueueListBackdrop(lazyListState)
                                   .glassQueueListBackground(queueBackground, queueGlassSettings)

            ) {
                if (!forceShimmer && search.filterQuery.isNotBlank() && !queueSearchPending && rowsOnDisplay.isEmpty()) {
                    item(key = "search_no_results") {
                        SearchEmptySpace(Modifier.fillParentMaxSize())
                    }
                }
                items(placeholderCount, key = { timelineWindows[it].uid.toString() }) { index ->
                    QueueGlassRowObjects(index, false) {
                        QueueSongShimmer(
                            song = null,
                            background = itemBackground,
                            isCurrent = timelineWindows[index].mediaItem.mediaId == currentMediaId,
                            hasReorderSlot = hasReorderSlot,
                            showReorderHandle = showReorderHandle,
                            showSelection = itemSelector.isActive,
                            handleAlpha = guestLockAlpha,
                        )
                    }
                }
                itemsIndexed(
                    items = rowsOnDisplay,
                    key = { _, row -> row.window.uid.toString() }
                ) { displayIndex, row ->
                    val window = row.window
                    val song = row.song

                    if (forceShimmer) {
                        QueueGlassRowObjects(displayIndex, false) {
                            QueueSongShimmer(
                                song = row.displaySong,
                                background = itemBackground,
                                isCurrent = currentMediaId == song.id,
                                hasReorderSlot = hasReorderSlot,
                                showReorderHandle = showReorderHandle,
                                showSelection = itemSelector.isActive,
                                handleAlpha = guestLockAlpha,
                            )
                        }
                        return@itemsIndexed
                    }

                    val isLocal by remember(song) { derivedStateOf { song.isLocal } }
                    val isDownloaded = isLocal || preview == null && isDownloadedSong(song.id)

                    val isLiked = likeStatesMap[song.id]
                    val inPlaylist = playlistStatesMap[song.id]

                    ReorderableItem(
                        reorderableLazyListState,
                        key = window.uid.toString()
                    ) { isDraggingItem ->
                        QueueGlassRowObjects(displayIndex, isDraggingItem) {
                        Box(
                            modifier = Modifier.fillMaxWidth()
                                               .animateItem()
                                               .then(if (preview != null && displayIndex == 0) {
                                                   Modifier.onGloballyPositioned { preview.previewRowsPlaced.value = it.size.height > 0 }
                                               } else Modifier)
                        ) {
                            if (showReorderHandle) {
                                Box(
                                    modifier = Modifier.padding( end = 16.dp ) // Accommodate horizontal padding of SongItem
                                        .size( 24.dp )
                                        .zIndex( 2f )
                                        .align( Alignment.CenterEnd )
                                        .draggableHandle(
                                            onDragStarted = {
                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            onDragStopped = {
                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        )
                                        // Capture only this passive sibling, including its native guest opacity.
                                        .glassQueueObjectBackdrop(isDraggingItem to guestLockAlpha)
                                        .alpha( guestLockAlpha ),
                                    contentAlignment = Alignment.Center
                                ) {

                                    IconButton(
                                        icon = R.drawable.reorder,
                                        color = if (isDraggingItem) colorPalette().accent else colorPalette().textDisabled,
                                        indication = rippleIndication,
                                        onClick = {},
                                    )
                                }
                            }

                            val mediaItem = playerMenuMediaItem(window.mediaItem, song)
                            SwipeableQueueItem(
                                mediaItem = mediaItem,
                                backgroundColor = itemBackground,
                                skipLikeQuery = true,
                                downloadStateParam = downloadsMapState[song.id]?.state ?: Download.STATE_STOPPED,
                                downloadedStateMediaParam = downloadStatesMap[song.id] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED,
                                swipeLeftActionParam = queueSwipeLeftAction,
                                swipeRightActionParam = queueSwipeRightAction,
                                onPlayNext = {
                                    val index = currentQueueIndex(window.uid)
                                    val currentIndex = player.currentMediaItemIndex
                                    if (listenTogetherGuestLock) {
                                        ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
                                    } else if (index !in 0 until player.mediaItemCount ||
                                        currentIndex !in 0 until player.mediaItemCount || index == currentIndex
                                    ) {
                                        reportQueueEdit(applied = false, playNext = true)
                                    } else {
                                        val targetIndex = if (index < currentIndex) currentIndex else currentIndex + 1
                                        if (index != targetIndex) player.moveMediaItem(index, targetIndex)
                                        reportQueueEdit(applied = true, playNext = true)
                                    }
                                },
                                onDownload = { startPlaylistRowDownload(context, mediaItem) },
                                onRemoveFromQueue = {
                                    if (!listenTogetherGuestLock) {
                                        val actualIndex = currentQueueIndex(window.uid)
                                        if (actualIndex >= 0 && actualIndex < player.mediaItemCount) {
                                            try {
                                                player.removeMediaItem( actualIndex )
                                                Toaster.s(
                                                    context.resources.getString(R.string.player_queue_deleted_item_format, song.cleanTitle())
                                                )
                                            } catch (e: IllegalArgumentException) {
                                                // Media item may have already been removed or index is invalid
                                                Timber.tag("Queue").e(e, "Failed to remove media item at index $actualIndex")
                                            }
                                        }
                                    }
                                },
                                onEnqueue = {
                                    if (!listenTogetherGuestLock) {
                                        player.enqueue(
                                            mediaItem,
                                            context
                                        )
                                    }
                                }
                            ) {
                                SongItem(
                                    song = row.displaySong,
                                    observeStoredMetadata = false,
                                    navController = navController,
                                    isLiked = isLiked,
                                    inPlaylist = inPlaylist,
                                    backgroundColor = itemBackground,
                                    playbackAlbumId = mediaItem.mediaMetadata.extras?.getString("albumId"),
                                    playbackAlbumTitle = mediaItem.mediaMetadata.albumTitle?.toString(),
                                    podcastBrowseId = window.mediaItem.podcastBrowseId,
                                    sourceMediaItem = { window.mediaItem },
                                    isRecommended = window.mediaItem.isSmartShuffleRecommendation,
                                    onMenuDestinationOpened = actions.onMenuDestinationOpened,
                                    trailingContent = {
                                        QueueSelectionCheckbox(window.uid, itemSelector)
                                        if (hasReorderSlot)
                                            Box( Modifier.width( 24.dp ) )
                                    },
                                    onClick = {
                                        val index = currentQueueIndex(window.uid)
                                        if (index < 0) return@SongItem
                                        if (player.currentMediaItemIndex == index) {
                                            if(player.shouldBePlaying)
                                                player.pause()
                                            else
                                                player.play()
                                        } else {
                                            player.seekToDefaultPosition(index)
                                            player.prepare()
                                            player.playWhenReady = true
                                        }

                                        search.hideIfEmpty()
                                    }
                                )
                            }
                        }
                        }
                    }
                }

                if (binder?.isLoadingRadio == true) {
                    items(3, key = { "loading_song_$it" }) {
                        QueueSongShimmer(
                            song = null,
                            background = itemBackground,
                            isCurrent = false,
                            hasReorderSlot = hasReorderSlot,
                            showReorderHandle = showReorderHandle,
                            showSelection = itemSelector.isActive,
                            handleAlpha = guestLockAlpha,
                        )
                    }
                }
            }
            }

            // Search overlays the queue: opening the keyboard must not resize the list.
            // The toolbar overlaps the panel's bottom only while the keyboard is closed.
            val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .padding(bottom = if (search.isVisible && !keyboardOpen) 60.dp + queueToolbarBottomInset() else 0.dp)
                    .imePadding(),
            ) { search.SearchBar(this) }
        }

        GlassFloatingActions(LocalQueueGlassBackdrop.current) {
            FloatingActionsContainerWithScrollToTop(
                lazyListState = lazyListState,
                modifier = Modifier.padding(bottom = Dimensions.miniPlayerHeight)
            )
        }
    }
}
