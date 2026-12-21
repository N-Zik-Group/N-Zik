package app.n_zik.android.ui.screens.playlist.actions

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavController
import timber.log.Timber
import app.n_zik.android.components.dialog.playlist.ImportPlaylistDialog
import app.n_zik.android.components.menu.playlist.CollectionImportStatus
import app.n_zik.android.components.menu.playlist.PlaylistOwner
import app.n_zik.android.components.menu.playlist.rememberCollectionAddAction
import app.n_zik.android.components.menu.playlist.withSourcePlaylistOwner
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.playlist.launchLoadedPlaylistImport
import app.n_zik.android.components.tab.controls.ItemSelector
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.components.menu.playlist.picker.PlaylistsMenu
import app.n_zik.android.ui.screens.playlist.loading.PlaylistBrowseScope
import app.n_zik.android.ui.screens.playlist.loading.completeImportTracks
import app.n_zik.android.ui.screens.playlist.loading.hasCompleteTracks
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.media.asSong
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.PlaylistPage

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
            val items = if (ownsBrowse() && (itemSelector.isActive || canAddLoadedSongs)) {
                selectedSongs().filterNot { it.key in unknownRatings }.map(Innertube.SongItem::asMediaItem)
            } else emptyList()
            if (items.isEmpty()) null else suspend { items.takeIf { ownsBrowse() } }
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
    val canImportCollection = browseId.isNotBlank() && !inPreview && !forceSongPlaceholders
    val importStatus = when {
        !canImportCollection -> CollectionImportStatus.Unavailable
        completeImportTracks?.isEmpty() == true -> CollectionImportStatus.Empty
        completeImportTracks != null -> CollectionImportStatus.Ready
        !offlineMode && (isInitialLoading || continuationLoading) -> CollectionImportStatus.Loading
        else -> CollectionImportStatus.Unavailable
    }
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
            if (ownsBrowse()) {
                val menuKey = menuState.transitionKey
                addToPlaylist.openPicker(onReturn?.let { returnToSource -> { if (ownsBrowse()) returnToSource() } })
                if (menuState.transitionKey != menuKey) scopedPickerEntry = menuState.presentationState.second
            }
        },
    )

    return OnlinePlaylistAddActionState(addAction, offlineMode, importStatus, completeImportTracks)
}
