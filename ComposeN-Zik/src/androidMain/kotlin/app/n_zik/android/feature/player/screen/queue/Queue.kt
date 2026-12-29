package app.n_zik.android.feature.player.screen.queue

import android.content.Context
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import sh.calvin.reorderable.ReorderableLazyGridState
import timber.log.Timber
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.app.navigation.tabs.controls.ItemDisplay
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.normalizedSongId
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.startPlaylistRowDownload
import app.n_zik.android.data.downloads.submission.completedDownloadRequestIds
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.autoLoadSongsInQueueKey
import app.n_zik.android.data.settings.queueSwipeLeftActionKey
import app.n_zik.android.data.settings.queueSwipeRightActionKey
import app.n_zik.android.data.settings.queueTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.rememberQueueScrollPositionKey
import app.n_zik.android.design.glass.actions.GlassFloatingActions
import app.n_zik.android.design.glass.feedback.glassGlobalIndication
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.queue.LocalQueueGlassBackdrop
import app.n_zik.android.design.glass.queue.LocalQueueRowBackdrop
import app.n_zik.android.design.glass.queue.glassQueueListBackdrop
import app.n_zik.android.design.glass.queue.glassQueueListBackground
import app.n_zik.android.design.glass.queue.queueContentBackground
import app.n_zik.android.design.glass.queue.rememberQueueRowGlassBackdrop
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.state.persist.persistList
import app.n_zik.android.design.state.persist.persistMap
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.playlists.components.PositionLock
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock as roomGuestLock
import app.n_zik.android.feature.player.components.queue.LocalQueueSmartShuffle
import app.n_zik.android.feature.player.components.queue.PlayerQueueRow
import app.n_zik.android.feature.player.components.queue.PlayerQueueSnapshot
import app.n_zik.android.feature.player.components.queue.QueueSmartShuffle
import app.n_zik.android.feature.player.components.queue.QueueToolBarState
import app.n_zik.android.feature.player.components.queue.findPlayerQueueWindowIndex
import app.n_zik.android.feature.player.components.queue.playerQueueBulkSongs
import app.n_zik.android.feature.player.components.queue.rememberPlayerQueueArtists
import app.n_zik.android.feature.player.components.queue.rememberPlayerQueueSnapshot
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.feature.player.options.QueueType
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.currentMediaItemIdAsState
import app.n_zik.android.playback.controls.currentWindow
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.reportQueueEdit
import app.n_zik.android.playback.controls.windows
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.isSmartShuffleRecommendation

@ExperimentalTextApi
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
    val display = Preference.remember(Preference.QUEUE_DISPLAY)
    val displayAction = ItemDisplay(LocalMenuState.current, display.value) { display.value = it }
    val forceShimmer = forceLoadingShimmerPreview()
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val player = preview?.player ?: binder?.player ?: return
    val coroutineScope = rememberCoroutineScope()
    val serviceGuestLock by roomGuestLock
    val listenTogetherGuestLock = LocalThemePreview.current == null && serviceGuestLock
    Box( Modifier.fillMaxSize() ) {
        val order = rememberQueueWindowOrder(player)
        var itemsOnDisplay by persistList<Song>( "queue/on_display" )
        val lazyGridState = rememberQueueGridState(player)
        val reorderableLazyGridState = rememberQueueDragState(
            lazyGridState, order, player, listenTogetherGuestLock, preview != null,
        )
        val itemSelector = ItemSelector<Any>()
        val positionLock = rememberQueuePositionLock(itemSelector, listenTogetherGuestLock)
        val search = Search(lazyGridState)
        LaunchedEffect(search.isVisible) {
            if (search.isVisible) onSearchOpened()
        }
        val queueSnapshot = rememberQueueSnapshot(order.windows, search, preview)
        val rowsOnDisplay = visibleQueueRows(order, queueSnapshot, search)
        val queueSearchPending = queueSnapshot.source !== order.windows ||
            queueSnapshot.input != search.filterQuery
        fun selectedQueueWindows() = selectedPlayerQueueWindows(
            itemSelector, search.filterQuery, order.windows, queueSearchPending, rowsOnDisplay,
        )
        fun getSongs() = playerQueueBulkSongs(queueSnapshot, selectedQueueWindows(), emptyList())
        LaunchedEffect(queueSnapshot) {
            itemsOnDisplay = queueSnapshot.songs
        }

        val isAutoFillEnabled by rememberPreference(autoLoadSongsInQueueKey, true)
        val isDiscoverClickable = binder?.service?.nzikRadio?.isRadioActive == true || isAutoFillEnabled
        val smartShuffle = LocalQueueSmartShuffle.current.takeIf { preview == null }
        val downloads = MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(
            initialValue = MyDownloadHelper.visibleDownloads.value,
            context = NzikDispatchers.DATA,
        )
        val actions = QueueActions(
            displayAction = displayAction,
            navController = navController,
            player = player,
            lazyGridState = lazyGridState,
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
                if (queueSnapshot.source !== order.windows || windows.isEmpty()) null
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
            hasDownload = { it in downloads.value },
        )
        val rowActions = queueRowActions(player, context, search, listenTogetherGuestLock, actions)
        BindQueueToolbar(player, order.windows, search, itemSelector, smartShuffle, actions, preview)
        QueueSurface(
            player, binder, display.value, lazyGridState, reorderableLazyGridState, order.windows,
            queueSnapshot, rowsOnDisplay, positionLock, search, itemSelector, queueSearchPending,
            forceShimmer, preview, listenTogetherGuestLock, downloads, navController, rowActions,
        )
        GlassFloatingActions(LocalQueueGlassBackdrop.current) {
            FloatingActionsContainerWithScrollToTop(
                lazyGridState = lazyGridState,
                modifier = Modifier.padding(bottom = Dimensions.miniPlayerHeight)
            )
        }
    }
}

@UnstableApi
@Composable
private fun rememberQueueGridState(player: Player): LazyGridState {
    val context = LocalContext.current
    val rememberQueueScrollPosition by rememberPreference(rememberQueueScrollPositionKey, true)
    return if (rememberQueueScrollPosition) {
        remember {
            context.persistMap?.getOrPut("queue/scroll_state") { LazyGridState() } as? LazyGridState ?: LazyGridState()
        }
    } else {
        rememberLazyGridState(initialFirstVisibleItemIndex = player.currentMediaItemIndex.coerceAtLeast(0))
    }
}

@Composable
private fun rememberQueuePositionLock(itemSelector: ItemSelector<Any>, listenTogetherGuestLock: Boolean): PositionLock {
    val positionLock = remember { PositionLock() }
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
    return positionLock
}

@UnstableApi
@Composable
private fun rememberQueueSnapshot(
    windowsInQueue: List<Timeline.Window>,
    search: Search,
    preview: ThemePreviewSession?,
): PlayerQueueSnapshot {
    val storedQueueSongIds = remember(windowsInQueue) {
        windowsInQueue.map { it.mediaItem.normalizedSongId }.distinct()
    }
    val storedQueueSongs by rememberSongRowMetadata(storedQueueSongIds)
    val storedQueueArtists = rememberPlayerQueueArtists(if (preview == null) storedQueueSongIds else emptyList())
    return rememberPlayerQueueSnapshot(
        windowsInQueue,
        search.filterQuery,
        storedSongs = storedQueueSongs,
        storedArtists = storedQueueArtists,
        unknownArtist = stringResource(R.string.metadata_unknown_artist),
    )
}

@UnstableApi
@Composable
private fun visibleQueueRows(
    order: QueueWindowOrder,
    queueSnapshot: PlayerQueueSnapshot,
    search: Search,
): List<PlayerQueueRow> {
    val windowsInQueue = order.windows
    // Drag order must update synchronously; all metadata conversion/search stays on MEDIA.
    return if (order.hasLocalOrder && search.filterQuery.isEmpty()) {
        remember(windowsInQueue, queueSnapshot) {
            windowsInQueue.mapNotNull { queueSnapshot.rowsByUid[it.uid] }
        }
    } else queueSnapshot.rows
}

@UnstableApi
private fun queueRowActions(
    player: Player,
    context: Context,
    search: Search,
    listenTogetherGuestLock: Boolean,
    actions: QueueActionPresentation,
): QueueRowActions {
    fun currentQueueIndex(uid: Any): Int = findPlayerQueueWindowIndex(player.currentTimeline, uid)
    return QueueRowActions(
        playNext = { uid ->
            if (listenTogetherGuestLock) {
                ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
            } else {
                val edit = player.moveQueueOccurrenceNext(currentQueueIndex(uid))
                reportQueueEdit(playNext = true, edit = edit)
            }
        },
        download = { startPlaylistRowDownload(context, it) },
        remove = { uid, song ->
            if (!listenTogetherGuestLock) removeQueueSong(context, player, currentQueueIndex(uid), song)
        },
        enqueue = { mediaItem ->
            if (!listenTogetherGuestLock) player.enqueueFromSwipe(mediaItem, context)
        },
        play = play@{ uid ->
            val index = currentQueueIndex(uid)
            if (index < 0) return@play
            player.playQueueOccurrence(index)
            search.hideIfEmpty()
        },
        onMenuDestinationOpened = actions.onMenuDestinationOpened,
    )
}

@UnstableApi
private fun removeQueueSong(context: Context, player: Player, actualIndex: Int, song: Song) {
    if (actualIndex >= 0 && actualIndex < player.mediaItemCount) {
        try {
            player.removeMediaItem(actualIndex)
            Toaster.s(context.resources.getString(R.string.player_queue_deleted_item_format, song.cleanTitle()))
        } catch (e: IllegalArgumentException) {
            Timber.tag("Queue").e(e, "Failed to remove media item at index $actualIndex")
        }
    }
}

@UnstableApi
@Composable
private fun BindQueueToolbar(
    player: Player,
    windowsInQueue: List<Timeline.Window>,
    search: Search,
    itemSelector: ItemSelector<Any>,
    smartShuffle: QueueSmartShuffle?,
    actions: QueueActionPresentation,
    preview: ThemePreviewSession?,
) {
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
}

@UnstableApi
@Composable
private fun QueueSurface(
    player: Player,
    binder: PlayerServiceModern.Binder?,
    preset: DisplayPreset,
    lazyGridState: LazyGridState,
    reorderableLazyGridState: ReorderableLazyGridState,
    timelineWindows: List<Timeline.Window>,
    queueSnapshot: PlayerQueueSnapshot,
    rowsOnDisplay: List<PlayerQueueRow>,
    positionLock: PositionLock,
    search: Search,
    itemSelector: ItemSelector<Any>,
    queueSearchPending: Boolean,
    forceShimmer: Boolean,
    preview: ThemePreviewSession?,
    listenTogetherGuestLock: Boolean,
    downloads: State<Map<String, Download>>,
    navController: NavController,
    rowActions: QueueRowActions,
) {
    val hapticFeedback = LocalHapticFeedback.current

    val rippleIndication = glassGlobalIndication(ripple(bounded = false))
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)
    val downloadsMapState by downloads
    val downloadedIds by remember {
        derivedStateOf { downloadsMapState.completedDownloadRequestIds() }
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
            Column(
                Modifier.fillMaxSize()
                    .glassQueueListBackdrop(lazyGridState)
                    .glassQueueListBackground(queueBackground, queueGlassSettings),
            ) {
                QueueRadioFilters(preview, listenTogetherGuestLock, search, itemSelector, binder)
                QueueListContent(
                    preset = preset,
                    lazyGridState = lazyGridState,
                    reorderableLazyGridState = reorderableLazyGridState,
                    timelineWindows = timelineWindows,
                    rowsOnDisplay = rowsOnDisplay,
                    search = search,
                    queueSearchPending = queueSearchPending,
                    forceShimmer = forceShimmer,
                    placeholderCount = placeholderCount,
                    currentMediaId = currentMediaId,
                    itemSelector = itemSelector,
                    hasReorderSlot = hasReorderSlot,
                    showReorderHandle = showReorderHandle,
                    guestLockAlpha = guestLockAlpha,
                    itemBackground = itemBackground,
                    preview = preview,
                    hapticFeedback = hapticFeedback,
                    rippleIndication = rippleIndication,
                    likeState = { likeStatesMap[it] },
                    isInPlaylist = { playlistStatesMap[it] },
                    downloadState = { downloadsMapState[it]?.state ?: Download.STATE_STOPPED },
                    downloadedStateMedia = { downloadStatesMap[it] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED },
                    queueSwipeLeftAction = { queueSwipeLeftAction },
                    queueSwipeRightAction = { queueSwipeRightAction },
                    isLoadingRadio = { binder?.isLoadingRadio == true },
                    navController = navController,
                    rowActions = rowActions,
                )
            }
        }

        QueueSearchOverlay(search)
    }
}

@UnstableApi
@Composable
private fun QueueRadioFilters(
    preview: ThemePreviewSession?,
    listenTogetherGuestLock: Boolean,
    search: Search,
    itemSelector: ItemSelector<Any>,
    binder: PlayerServiceModern.Binder?,
) {
    if (preview == null && !listenTogetherGuestLock && !search.isVisible && !itemSelector.isActive) {
        binder?.service?.radioOrNull?.let { RadioFilters(it) }
    }
}
