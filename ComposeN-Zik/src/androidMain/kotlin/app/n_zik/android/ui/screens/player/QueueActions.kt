package app.n_zik.android.ui.screens.player

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import timber.log.Timber

import app.n_zik.android.components.dialog.common.RenderAboveMenu
import app.n_zik.android.components.dialog.export.ExportSongsToCSVDialog
import app.n_zik.android.components.dialog.tab.DeleteAllDownloadedSongsDialog
import app.n_zik.android.components.dialog.tab.DownloadAllSongsDialog
import app.n_zik.android.components.menu.playlist.rememberCollectionAddAction
import app.n_zik.android.components.settings.ui.ToolbarAction
import app.n_zik.android.components.settings.ui.ToolbarSurface
import app.n_zik.android.components.settings.ui.queuePlaylistActionAnchor
import app.n_zik.android.components.settings.ui.visibleActions
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.components.tab.Locator
import app.n_zik.android.components.tab.Search
import app.n_zik.android.components.ui.CollectionFavoritesKind
import app.n_zik.android.components.ui.rememberCollectionFavoritesButton
import app.n_zik.android.components.ui.screens.player.DeleteFromQueue
import app.n_zik.android.components.ui.screens.player.Discover
import app.n_zik.android.components.ui.screens.player.QueueArrow
import app.n_zik.android.components.ui.screens.player.QueueSmartShuffle
import app.n_zik.android.components.ui.screens.player.Repeat
import app.n_zik.android.components.ui.screens.player.ShuffleQueue
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.enums.QueueLoopType
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.themed.n_zik.component.playlist.PositionLock
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.tab.toolbar.Button
import app.n_zik.android.ui.components.tab.toolbar.Dialog
import app.n_zik.android.ui.components.tab.toolbar.Icon
import app.n_zik.android.ui.components.themed.PlaylistsMenu
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.normalizedSongId

internal class QueueActionPresentation(
    val buttons: List<Button>,
    val closeButton: Icon?,
    val onClose: () -> Unit,
    val onMenuDestinationOpened: (() -> Unit)?,
)

@UnstableApi
@Composable
internal fun QueueActions(
    navController: NavController,
    player: Player,
    lazyListState: LazyListState,
    coroutineScope: CoroutineScope,
    itemSelector: ItemSelector<Any>,
    search: Search,
    positionLock: PositionLock,
    smartShuffle: QueueSmartShuffle?,
    isDiscoverClickable: Boolean,
    onDiscoverClick: () -> Unit,
    onDismiss: (QueueLoopType) -> Unit,
    onDestinationOpened: ((QueueLoopType) -> Unit)?,
    selectedQueueWindows: () -> List<Timeline.Window>,
    getSongs: () -> List<Song>,
    captureExport: () -> (suspend () -> List<Song>?)?,
    locateCurrentWindow: () -> Int,
    selectionResultsReady: Boolean,
    canSelect: () -> Boolean,
    hasDownload: (String) -> Boolean,
): QueueActionPresentation {
    val exportDialog = ExportSongsToCSVDialog.deferred(
        playlistName = "",
        capture = captureExport,
        selectionActive = { itemSelector.isActive },
        requireCapture = true,
    )
    val shuffle = ShuffleQueue(player, lazyListState, coroutineScope, itemSelector) {
        selectedQueueWindows().mapTo(LinkedHashSet()) { it.uid }
    }
    val discover = Discover(isDiscoverClickable, onDiscoverClick)
    val offlineMode by OfflineMode.rememberEnabled()
    val smartShuffleAction = smartShuffle?.toolbarAction(selectionAllowsAction = !itemSelector.isActive)
    val repeat = Repeat.init()
    val revealMenuDestination = onDestinationOpened?.let { reveal -> { reveal(repeat.type) } }
    val deleteDialog = DeleteFromQueue(player, itemSelector) {
        selectedQueueWindows().mapTo(LinkedHashSet()) { it.uid }
    }
    val addToPlaylist = PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = {
            val songs = getSongs()
            if (itemSelector.isActive && songs.isEmpty()) null else suspend { songs.map(Song::asMediaItem) }
        },
        onFailure = { throwable, preview ->
            Timber.tag("Queue").e(throwable, "Failed to add songs to playlist ${preview.playlist.name}")
        },
        itemSelector = itemSelector,
        allowImportChoice = false,
        localDestinationsOnly = selectedQueueWindows().any { it.mediaItem.isLocal },
        onMenuDestinationOpened = revealMenuDestination,
    )
    val closeQueue = { onDismiss(repeat.type) }
    val queueArrow = QueueArrow(closeQueue)
    val locator = Locator.forQueue(lazyListState, locateCurrentWindow)

    fun downloadableSongs() = getSongs().filterNot { it.isLocal }.distinctBy(Song::id)
    val downloadAllDialog = DownloadAllSongsDialog(::downloadableSongs)
    val deleteAllDownloadedDialog = DeleteAllDownloadedSongsDialog(::downloadableSongs)

    exportDialog.Render()
    val menuState = LocalMenuState.current
    (deleteDialog as Dialog).RenderAboveMenu(menuState)
    downloadAllDialog.RenderAboveMenu(menuState)
    deleteAllDownloadedDialog.RenderAboveMenu(menuState)

    val favorites = rememberCollectionFavoritesButton(
        mediaItems = if (!itemSelector.isActive || !selectionResultsReady) emptyList()
            else selectedQueueWindows().map { it.mediaItem },
        kind = CollectionFavoritesKind.Queue,
    )
    val visibleToolbarActions = ToolbarSurface.QUEUE.visibleActions()
    val playlistActions = rememberCollectionAddAction(
        sourceId = "player-queue",
        menuState = menuState,
        canImportCollection = false,
        hasTracks = ToolbarAction.ADD_TO_PLAYLIST in visibleToolbarActions && getSongs().isNotEmpty(),
        supportsAdd = ToolbarAction.ADD_TO_PLAYLIST in visibleToolbarActions,
        supportsExport = ToolbarAction.EXPORT in visibleToolbarActions,
        importFromCurrentCollection = false,
        canExport = ToolbarAction.EXPORT in visibleToolbarActions && getSongs().isNotEmpty(),
        openImport = {},
        openPicker = addToPlaylist::openPicker,
        openExport = exportDialog::onShortClick,
    )
    val actions = buildMap<ToolbarAction, Button> {
        put(ToolbarAction.LOCATE, locator)
        put(ToolbarAction.SEARCH, search)
        if (!offlineMode) {
            put(ToolbarAction.DISCOVER, discover)
            put(ToolbarAction.DOWNLOAD, itemSelector.guard(downloadAllDialog) {
                val excluded = downloadAllDialog.excludedIds()
                selectedQueueWindows().any {
                    !it.mediaItem.isLocal && it.mediaItem.normalizedSongId !in excluded
                }
            })
        }
        put(ToolbarAction.DELETE_DOWNLOADS, itemSelector.guard(deleteAllDownloadedDialog) {
            selectedQueueWindows().any {
                !it.mediaItem.isLocal && hasDownload(it.mediaItem.normalizedSongId)
            }
        })
        put(ToolbarAction.POSITION_LOCK, positionLock)
        put(ToolbarAction.REPEAT, repeat)
        put(ToolbarAction.SHUFFLE, itemSelector.guard(shuffle) { selectedQueueWindows().size > 1 })
        if (smartShuffleAction != null) put(ToolbarAction.SMART_SHUFFLE, smartShuffleAction)
        put(ToolbarAction.SELECT, itemSelector.selectionButton(canSelect))
        put(ToolbarAction.FAVORITES, favorites)
        put(ToolbarAction.REMOVE, deleteDialog)
        put(ToolbarAction.CLOSE_QUEUE, queueArrow)
        val playlistAnchor = visibleToolbarActions.queuePlaylistActionAnchor()
        if (playlistAnchor != null) put(playlistAnchor, playlistActions)
    }
    return QueueActionPresentation(
        buttons = visibleToolbarActions.mapNotNull(actions::get),
        closeButton = queueArrow.takeIf { ToolbarAction.CLOSE_QUEUE in visibleToolbarActions },
        onClose = closeQueue,
        onMenuDestinationOpened = revealMenuDestination,
    )
}
