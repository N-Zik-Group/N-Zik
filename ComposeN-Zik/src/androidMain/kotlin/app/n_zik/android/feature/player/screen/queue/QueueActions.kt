package app.n_zik.android.feature.player.screen.queue

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import timber.log.Timber
import app.n_zik.android.feature.player.components.queue.QueueSmartShuffle
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.feature.backup.exporting.dialog.ExportSongsToCSVDialog
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.queuePlaylistActionAnchor
import app.n_zik.android.feature.settings.components.ui.visibleActions
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Locator
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Dialog
import app.n_zik.android.app.navigation.tabs.toolbar.Icon
import app.n_zik.android.design.collection.CollectionFavoritesKind
import app.n_zik.android.design.collection.rememberCollectionFavoritesButton
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.QueueEditResult
import app.n_zik.android.playback.controls.shouldBePlaying
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.feature.library.playlists.components.PositionLock
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.normalizedSongId

internal class QueueActionPresentation(
    val buttons: List<Button>,
    val closeButton: Icon?,
    val onClose: () -> Unit,
    val onMenuDestinationOpened: (() -> Unit)?,
)

internal class QueueActionTargets(
    val hasTracks: Boolean,
    val localOnly: Boolean,
    val favorites: List<MediaItem>,
)

@UnstableApi
@Composable
internal fun rememberQueueActionTargets(
    windows: List<Timeline.Window>,
    includeFavorites: Boolean,
): QueueActionTargets = remember(windows, includeFavorites) {
    val favorites = if (includeFavorites) ArrayList<MediaItem>(windows.size) else null
    var localOnly = false
    for (window in windows) {
        favorites?.add(window.mediaItem)
        if (window.mediaItem.isLocal) {
            localOnly = true
            if (favorites == null) break
        }
    }
    QueueActionTargets(windows.isNotEmpty(), localOnly, favorites.orEmpty())
}

@UnstableApi
@Composable
internal fun QueueActions(
    navController: NavController,
    player: Player,
    lazyGridState: LazyGridState,
    displayAction: Button,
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
    val shuffle = ShuffleQueue(player, lazyGridState, coroutineScope, itemSelector) {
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
    // Rendering shares one selection. Commands still capture live targets at click time.
    val targets = rememberQueueActionTargets(selectedQueueWindows(), itemSelector.isActive && selectionResultsReady)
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
        localDestinationsOnly = targets.localOnly,
        onMenuDestinationOpened = revealMenuDestination,
    )
    val closeQueue = { onDismiss(repeat.type) }
    val queueArrow = QueueArrow(closeQueue)
    val locator = Locator.forQueue(lazyGridState, locateCurrentWindow)

    fun downloadableSongs() = getSongs().filterNot { it.isLocal }.distinctBy(Song::id)
    val downloadAllDialog = DownloadAllSongsDialog(::downloadableSongs)
    val deleteAllDownloadedDialog = DeleteAllDownloadedSongsDialog(::downloadableSongs)

    exportDialog.Render()
    val menuState = LocalMenuState.current
    (deleteDialog as Dialog).RenderAboveMenu(menuState)
    downloadAllDialog.RenderAboveMenu(menuState)
    deleteAllDownloadedDialog.RenderAboveMenu(menuState)

    val favorites = rememberCollectionFavoritesButton(
        mediaItems = targets.favorites,
        kind = CollectionFavoritesKind.Queue,
    )
    val visibleToolbarActions = ToolbarSurface.QUEUE.visibleActions()
    val playlistActions = rememberCollectionAddAction(
        sourceId = "player-queue",
        menuState = menuState,
        canImportCollection = false,
        hasTracks = ToolbarAction.ADD_TO_PLAYLIST in visibleToolbarActions && targets.hasTracks,
        supportsAdd = ToolbarAction.ADD_TO_PLAYLIST in visibleToolbarActions,
        supportsExport = ToolbarAction.EXPORT in visibleToolbarActions,
        importFromCurrentCollection = false,
        canExport = ToolbarAction.EXPORT in visibleToolbarActions && targets.hasTracks,
        openImport = {},
        openPicker = addToPlaylist::openPicker,
        openExport = exportDialog::onShortClick,
    )
    val actions = buildMap<ToolbarAction, Button> {
        put(ToolbarAction.LOCATE, locator)
        put(ToolbarAction.SEARCH, search)
        put(ToolbarAction.DISPLAY, displayAction)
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

/** Moving an earlier occurrence past the current one shifts the current index back by one. */
internal fun Player.moveQueueOccurrenceNext(index: Int): QueueEditResult? {
    val current = currentMediaItemIndex
    val indices = 0 until mediaItemCount
    if (index !in indices || current !in indices || index == current) return null
    val item = getMediaItemAt(index)
    val next = if (index < current) current else current + 1
    if (index != next) moveMediaItem(index, next)
    return QueueEditResult(1, item)
}

internal fun Player.playQueueOccurrence(index: Int) {
    if (currentMediaItemIndex == index) {
        if (shouldBePlaying) pause() else play()
    } else {
        seekToDefaultPosition(index)
        prepare()
        playWhenReady = true
    }
}
