package app.n_zik.android.feature.home.screen.songs

import androidx.compose.runtime.Composable
import app.n_zik.android.app.navigation.tabs.collection.SmartTrash
import app.n_zik.android.app.navigation.tabs.collection.canUseSmartTrash
import app.n_zik.android.app.navigation.tabs.collection.isGlobalStreamingCleanup
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.sync.isYouTubeSyncEnabled
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.backup.exporting.dialog.CacheExportUi
import app.n_zik.android.feature.backup.exporting.dialog.ExportSongsToCSVDialog
import app.n_zik.android.feature.home.screen.songs.overlays.privateMusicButton
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.feature.library.playlists.dialog.ImportPlaylistFormatDialog
import app.n_zik.android.feature.library.songs.dialog.update.UpdateSongDialog
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isUnmatched

@Composable
internal fun homeSongsToolbarButtons(
    toolbarOrder: HomeSongsToolbarOrder,
    itemSize: ItemSize,
    builtInPlaylist: BuiltInPlaylist,
    isOffline: () -> Boolean,
    isThemePreview: Boolean,
    hasPlayer: Boolean,
    matchRunning: Boolean,
    hasUnmatchedSongs: () -> Boolean,
    hasStreamingData: () -> Boolean,
    getSongs: () -> List<Song>,
    getRemoteSongs: () -> List<Song>,
    visibleSongs: () -> List<Song>,
    hasEligibleSelection: () -> Boolean,
    itemSelector: ItemSelector<Song>,
    topPlaylists: Button,
    songSort: Button,
    isCustomSort: () -> Boolean,
    positionLock: Button,
    search: Button,
    locator: Button,
    downloadAllDialog: MenuIcon,
    deleteDownloadsDialog: MenuIcon,
    updateSongsDialog: MenuIcon,
    shuffle: MenuIcon,
    smartShuffle: Button,
    playNext: MenuIcon,
    enqueue: MenuIcon,
    addToFavorite: MenuIcon,
    addPlaylistAction: Button,
    cacheExportAction: MenuIcon,
    smartTrash: MenuIcon,
    localMatchButton: MenuIcon,
): MutableList<Button> {
    return mutableListOf<Button>().apply {
        toolbarOrder.visible.forEach { id ->
            if (addSongLayoutAction(
                    id, builtInPlaylist, itemSize, topPlaylists, songSort, isCustomSort, positionLock, search, locator,
                )
            ) return@forEach
            if (addSongDownloadAction(
                    id, builtInPlaylist, isOffline, itemSelector, getRemoteSongs, downloadAllDialog,
                    deleteDownloadsDialog, updateSongsDialog,
                )
            ) return@forEach
            if (addSongPlaybackAction(
                    id, itemSelector, hasPlayer, getSongs, shuffle, isOffline, smartShuffle,
                    visibleSongs, playNext, enqueue, addToFavorite, hasEligibleSelection,
                )
            ) return@forEach
            when (id) {
                toolbarOrder.playlistAnchor -> add(addPlaylistAction)
                "sync_ytm_likes" -> if (!isOffline() && builtInPlaylist == BuiltInPlaylist.Favorites && isYouTubeSyncEnabled()) add(likedSongsSyncButton())
                "export_cache" -> addCacheExport(
                    builtInPlaylist, itemSelector, cacheExportAction, hasPlayer, hasEligibleSelection,
                )
                else -> addSongManagementAction(
                    id, itemSelector, builtInPlaylist, smartTrash, getRemoteSongs, hasStreamingData,
                    isThemePreview, matchRunning, isOffline, hasUnmatchedSongs, localMatchButton, getSongs,
                )
            }
        }
    }
}

private fun MutableList<Button>.addSongLayoutAction(
    id: String,
    builtInPlaylist: BuiltInPlaylist,
    itemSize: ItemSize,
    topPlaylists: Button,
    songSort: Button,
    isCustomSort: () -> Boolean,
    positionLock: Button,
    search: Button,
    locator: Button,
): Boolean {
    when (id) {
        "sort" -> add(if (builtInPlaylist == BuiltInPlaylist.Top) topPlaylists else songSort)
        "position_lock" -> if (builtInPlaylist != BuiltInPlaylist.Top && isCustomSort()) add(positionLock)
        "search" -> add(search)
        "locator" -> add(locator)
        "display" -> itemSize.displayButton?.let { add(it) }
        else -> return false
    }
    return true
}

private fun MutableList<Button>.addSongDownloadAction(
    id: String,
    builtInPlaylist: BuiltInPlaylist,
    isOffline: () -> Boolean,
    itemSelector: ItemSelector<Song>,
    getRemoteSongs: () -> List<Song>,
    downloadAllDialog: MenuIcon,
    deleteDownloadsDialog: MenuIcon,
    updateSongsDialog: MenuIcon,
): Boolean {
    when (id) {
        "download_all" -> if (!isOffline() && builtInPlaylist != BuiltInPlaylist.OnDevice) {
            add(itemSelector.guard(downloadAllDialog) { getRemoteSongs().isNotEmpty() })
        }
        "delete_downloads" -> if (builtInPlaylist != BuiltInPlaylist.OnDevice) {
            add(itemSelector.guard(deleteDownloadsDialog) { getRemoteSongs().isNotEmpty() })
        }
        "update" -> if (!isOffline() && builtInPlaylist != BuiltInPlaylist.OnDevice) {
            add(itemSelector.guard(updateSongsDialog) { getRemoteSongs().isNotEmpty() })
        }
        else -> return false
    }
    return true
}

private fun MutableList<Button>.addSongPlaybackAction(
    id: String,
    itemSelector: ItemSelector<Song>,
    hasPlayer: Boolean,
    getSongs: () -> List<Song>,
    shuffle: MenuIcon,
    isOffline: () -> Boolean,
    smartShuffle: Button,
    visibleSongs: () -> List<Song>,
    playNext: MenuIcon,
    enqueue: MenuIcon,
    addToFavorite: MenuIcon,
    hasEligibleSelection: () -> Boolean,
): Boolean {
    when (id) {
        "shuffle" -> add(itemSelector.guard(shuffle) { hasPlayer && getSongs().any { !it.isUnmatched } })
        "smart_shuffle" -> if (!isOffline()) add(smartShuffle)
        "item_selector" -> add(itemSelector.guard(itemSelector) { itemSelector.isActive || visibleSongs().isNotEmpty() })
        "play_next" -> add(itemSelector.guard(playNext, hasEligibleSelection))
        "enqueue" -> add(itemSelector.guard(enqueue, hasEligibleSelection))
        "add_to_favorite" -> add(itemSelector.guard(addToFavorite, hasEligibleSelection))
        else -> return false
    }
    return true
}

private fun MutableList<Button>.addCacheExport(
    builtInPlaylist: BuiltInPlaylist,
    itemSelector: ItemSelector<Song>,
    cacheExportAction: MenuIcon,
    hasPlayer: Boolean,
    hasEligibleSelection: () -> Boolean,
) {
    if (builtInPlaylist == BuiltInPlaylist.Offline || builtInPlaylist == BuiltInPlaylist.Downloaded) {
        add(itemSelector.guard(cacheExportAction) { hasPlayer && hasEligibleSelection() })
    }
}

private fun MutableList<Button>.addSongManagementAction(
    id: String,
    itemSelector: ItemSelector<Song>,
    builtInPlaylist: BuiltInPlaylist,
    smartTrash: MenuIcon,
    getRemoteSongs: () -> List<Song>,
    hasStreamingData: () -> Boolean,
    isThemePreview: Boolean,
    matchRunning: Boolean,
    isOffline: () -> Boolean,
    hasUnmatchedSongs: () -> Boolean,
    localMatchButton: MenuIcon,
    getSongs: () -> List<Song>,
) {
    when (id) {
        "smart_trash" -> if (builtInPlaylist != BuiltInPlaylist.OnDevice) add(itemSelector.guard(smartTrash) {
            val selectionActive = itemSelector.isActive
            canUseSmartTrash(
                builtInPlaylist,
                selectionActive,
                hasRows = !isGlobalStreamingCleanup(builtInPlaylist, selectionActive) && getRemoteSongs().isNotEmpty(),
                hasStreamingData = hasStreamingData(),
            )
        })
        "match" -> if (!isThemePreview && builtInPlaylist != BuiltInPlaylist.OnDevice &&
            (matchRunning || (!isOffline() && hasUnmatchedSongs()))
        ) add(itemSelector.guard(localMatchButton) { matchRunning || getSongs().any(Song::isUnmatched) })
    }
}

@Composable
internal fun HomeSongsToolbarDialogs(
    queueMenuState: MenuState,
    importMenu: ImportPlaylistFormatDialog,
    exportDialog: ExportSongsToCSVDialog,
    cacheExport: CacheExportUi,
    downloadAllDialog: DownloadAllSongsDialog,
    deleteDownloadsDialog: DeleteAllDownloadedSongsDialog,
    updateSongsDialog: UpdateSongDialog,
    smartTrash: SmartTrash,
) {
    importMenu.Render(privateMusicButton())
    exportDialog.Render()

    cacheExport.renderDialogs(queueMenuState)

    downloadAllDialog.RenderAboveMenu(queueMenuState)
    deleteDownloadsDialog.RenderAboveMenu(queueMenuState)
    updateSongsDialog.RenderAboveMenu(queueMenuState)
    smartTrash.RenderAboveMenu(queueMenuState)
}
