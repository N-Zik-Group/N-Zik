package app.n_zik.android.feature.library.playlists.screen.actions

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import timber.log.Timber
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.youtube.playlist.PlaylistBrowseScope
import app.n_zik.android.data.youtube.playlist.completeImportTracks
import app.n_zik.android.data.youtube.playlist.hasCompleteTracks
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.playlists.components.launchLoadedPlaylistImport
import app.n_zik.android.feature.library.playlists.dialog.ImportPlaylistDialog
import app.n_zik.android.feature.library.playlists.menu.actions.CollectionImportStatus
import app.n_zik.android.feature.library.playlists.menu.actions.PlaylistOwner
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.feature.library.playlists.menu.actions.withSourcePlaylistOwner
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playlist.PlaylistPage

internal data class OnlinePlaylistAddActionState(
    val action: MenuIcon,
    val offlineMode: Boolean,
    val importStatus: CollectionImportStatus,
    val completeImportTracks: List<Innertube.SongItem>?,
)

@Composable
internal fun rememberOnlinePlaylistAddAction(
    navController: NavController,
    browseId: String,
    browseScope: PlaylistBrowseScope?,
    context: Context,
    menuState: MenuState,
    itemSelector: ItemSelector<Song>,
    playlistPage: PlaylistPage?,
    headerTitle: String?,
    sourceOwner: PlaylistOwner?,
    inPreview: Boolean,
    forceSongPlaceholders: Boolean,
    isInitialLoading: Boolean,
    continuationLoading: Boolean,
    selectedSongs: () -> List<Innertube.SongItem>,
    hasActionSongs: Boolean,
    ownsBrowse: () -> Boolean,
): OnlinePlaylistAddActionState {
    // The picker can use loaded tracks once pagination settles. Full import requires every page.
    val canAddLoadedSongs = playlistPage != null && !continuationLoading && !forceSongPlaceholders
    val unknownRatings = playlistPage?.songsRatingUnknownIds.orEmpty()
    val addToPlaylist = PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = {
            capturePlaylistItems(ownsBrowse, itemSelector, canAddLoadedSongs, selectedSongs, unknownRatings)
        },
        onFailure = { error, _ -> Timber.tag("PlaylistSongList").e(error, "Could not add items to playlist") },
        itemSelector = itemSelector,
        partialSource = !itemSelector.isActive && (playlistPage?.hasCompleteTracks == false || unknownRatings.isNotEmpty()),
    )
    var scopedPickerEntry by remember { mutableStateOf<MenuState.Entry?>(null) }
    DisposableEffect(menuState, browseScope) {
        onDispose {
            if (!ownsBrowse() && scopedPickerEntry?.let(menuState::containsEntry) == true) menuState.hide()
        }
    }
    val offlineMode by OfflineMode.rememberEnabled()
    val completeImportTracks = playlistPage?.completeImportTracks()
    val importStatus = playlistImportStatus(
        browseId, inPreview, forceSongPlaceholders, completeImportTracks, isInitialLoading, continuationLoading,
    ) { offlineMode }
    val importPlaylistDialog = key(browseId) {
        ImportPlaylistDialog(
            initialValue = headerTitle.orEmpty(),
            unavailableMessage = importStatus.unavailableMessage,
        ) { text ->
            val playlist = Playlist(name = text, browseId = browseId).withSourcePlaylistOwner(sourceOwner)
            launchLoadedPlaylistImport(context, playlist, completeImportTracks?.map(Innertube.SongItem::asSong), ownsBrowse)
        }
    }
    importPlaylistDialog.RenderAboveMenu(menuState)
    val addAction = rememberCollectionAddAction(
        sourceId = browseId,
        menuState = menuState,
        canImportCollection = importStatus.canOpenImport && !itemSelector.isActive,
        hasTracks = hasActionSongs && (itemSelector.isActive || canAddLoadedSongs),
        importDialogOpen = importPlaylistDialog.isActive,
        openImport = importPlaylistDialog::open,
        openPicker = { onReturn ->
            openScopedPicker(ownsBrowse, menuState, addToPlaylist, onReturn) { scopedPickerEntry = it }
        },
    )

    return OnlinePlaylistAddActionState(addAction, offlineMode, importStatus, completeImportTracks)
}

private fun capturePlaylistItems(
    ownsBrowse: () -> Boolean,
    itemSelector: ItemSelector<Song>,
    canAddLoadedSongs: Boolean,
    selectedSongs: () -> List<Innertube.SongItem>,
    unknownRatings: Set<String>,
): (suspend () -> List<MediaItem>?)? {
    val items = if (ownsBrowse() && (itemSelector.isActive || canAddLoadedSongs)) {
        selectedSongs().filterNot { it.key in unknownRatings }.map(Innertube.SongItem::asMediaItem)
    } else emptyList()
    return if (items.isEmpty()) null else suspend { items.takeIf { ownsBrowse() } }
}

private fun playlistImportStatus(
    browseId: String,
    inPreview: Boolean,
    forceSongPlaceholders: Boolean,
    completeImportTracks: List<Innertube.SongItem>?,
    isInitialLoading: Boolean,
    continuationLoading: Boolean,
    offlineMode: () -> Boolean,
): CollectionImportStatus {
    val canImportCollection = browseId.isNotBlank() && !inPreview && !forceSongPlaceholders
    return when {
        !canImportCollection -> CollectionImportStatus.Unavailable
        completeImportTracks?.isEmpty() == true -> CollectionImportStatus.Empty
        completeImportTracks != null -> CollectionImportStatus.Ready
        !offlineMode() && (isInitialLoading || continuationLoading) -> CollectionImportStatus.Loading
        else -> CollectionImportStatus.Unavailable
    }
}

private fun openScopedPicker(
    ownsBrowse: () -> Boolean,
    menuState: MenuState,
    addToPlaylist: PlaylistsMenu,
    onReturn: (() -> Unit)?,
    onOpened: (MenuState.Entry?) -> Unit,
) {
    if (ownsBrowse()) {
        val menuKey = menuState.transitionKey
        addToPlaylist.openPicker(onReturn?.let { returnToSource -> { if (ownsBrowse()) returnToSource() } })
        if (menuState.transitionKey != menuKey) onOpened(menuState.presentationState.second)
    }
}
