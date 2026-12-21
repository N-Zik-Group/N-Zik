package app.n_zik.android.feature.home.screen.library

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.feature.backup.exporting.dialog.ExportSongsToCSVDialog
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.rememberCollectionSmartShuffle
import app.n_zik.android.feature.home.screen.queueHomeCollection
import app.n_zik.android.feature.home.screen.rememberHomeSongAction
import app.n_zik.android.data.database.mappings.podcastSourceBrowseId
import app.n_zik.android.feature.library.options.PlaylistsType
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isUnmatchedImport
import app.n_zik.android.design.menu.actions.Enqueue
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.addNextOffMain
import app.n_zik.android.playback.controls.enqueueOffMain

internal data class HomeLibraryTrackActions(
    val shuffle: SongShuffler,
    val smartShuffle: CollectionSmartShuffle,
    val playNext: MenuIcon,
    val enqueue: MenuIcon,
    val addToPlaylist: PlaylistsMenu,
    val exportDialog: ExportSongsToCSVDialog,
)

@UnstableApi
@Composable
internal fun rememberHomeLibraryTrackActions(
    context: Context,
    previewSession: ThemePreviewSession?,
    gridReady: Boolean,
    playlistType: PlaylistsType,
    filteredItems: List<PlaylistPreview>,
    playlistIdsWithDeviceTracks: Set<Long>,
    actionTargets: () -> List<PlaylistPreview>,
    itemSelector: ItemSelector<PlaylistPreview>,
    binder: PlayerServiceModern.Binder?,
    menuState: MenuState,
    navController: NavController,
    browsingRestoreScope: () -> String?,
): HomeLibraryTrackActions {
    val action = rememberHomeSongAction("HomeLibrary") {
        if (!gridReady || previewSession != null) return@rememberHomeSongAction null
        captureHomeLibraryTracks(
            context = context,
            targets = actionTargets(),
            selectionActive = itemSelector.isActive,
            deviceOnly = playlistType == PlaylistsType.OnDevice,
        )
    }
    val smartShuffle = rememberCollectionSmartShuffle(
        key = filteredItems,
        enabled = gridReady && playlistType != PlaylistsType.OnDevice && previewSession == null &&
            filteredItems.any { it.songCount > 0 && podcastSourceBrowseId(it.playlist.browseId) == null },
        actionEnabled = !itemSelector.isActive,
        loadSource = { action.snapshot()?.invoke().orEmpty().filter { !it.first.isUnmatchedImport && podcastSourceBrowseId(it.second?.browseId) == null }.map { it.first } },
    )
    val shuffle = SongShuffler.deferredMediaItems {
        val includeRecommendations = !itemSelector.isActive
        val load = action.captureHomeLibraryMediaItems(forPlayback = true)
        load?.let { suspend { it()?.let { tracks -> if (includeRecommendations) smartShuffle.mix(tracks) else tracks } } }
    }
    fun queueSelection(playNext: Boolean) {
        val player = binder?.player ?: return
        val load = action.captureHomeLibraryMediaItems(forPlayback = true) ?: return
        val endSelection = itemSelector.captureSelectionCompletion()
        val menuKey = menuState.transitionKey
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            val queued = queueHomeCollection(load) { items ->
                if (playNext) player.addNextOffMain(items, context)
                else player.enqueueOffMain(items, context)
            }
            if (queued) {
                endSelection()
                if (menuState.isCurrentMenu(menuKey)) menuState.hide()
            }
        }
    }

    val playNext = PlayNext(dismissOnClick = false) { queueSelection(playNext = true) }
    val enqueue = Enqueue(dismissOnClick = false) { queueSelection(playNext = false) }
    val addToPlaylist = PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = { action.captureHomeLibraryMediaItems(forPlayback = false) },
        onFailure = { error, preview ->
            Timber.tag("HomeLibrary").e(error, "Failed to add songs to playlist ${preview.playlist.name}")
        },
        itemSelector = itemSelector,
        localDestinationsOnly = playlistType == PlaylistsType.OnDevice ||
            (playlistIdsWithDeviceTracks.isNotEmpty() && actionTargets().any { it.playlist.id in playlistIdsWithDeviceTracks }),
    )
    val exportDialog = ExportSongsToCSVDialog.deferred(
        "Library",
        { action.snapshot()?.let { load -> suspend { load()?.map { it.first } } } },
        selectionActive = { itemSelector.isActive },
        browsingRestoreScope = browsingRestoreScope,
    )
    return HomeLibraryTrackActions(shuffle, smartShuffle, playNext, enqueue, addToPlaylist, exportDialog)
}
