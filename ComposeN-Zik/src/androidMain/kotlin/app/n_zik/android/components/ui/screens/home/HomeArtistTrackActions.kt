package app.n_zik.android.components.ui.screens.home

import app.n_zik.android.core.ondevice.scanDeviceLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.components.menu.isCurrentMenu
import app.n_zik.android.core.database.Database
import app.n_zik.android.ui.components.themed.Enqueue
import app.n_zik.android.ui.components.themed.PlayNext
import app.n_zik.android.components.ui.rememberCollectionSmartShuffle
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.models.Song
import app.n_zik.android.utils.player.addNextOffMain
import app.n_zik.android.utils.player.enqueueOffMain
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.enums.ArtistsType
import app.n_zik.android.models.Artist
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.core.ondevice.isDeviceArtistId
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import app.n_zik.android.components.tab.SongShuffler
import app.n_zik.android.components.dialog.export.ExportSongsToCSVDialog
import app.n_zik.android.ui.components.themed.PlaylistsMenu
import androidx.navigation.NavController
import timber.log.Timber
import android.content.Context
import app.n_zik.android.components.settings.appearance.preview.ThemePreviewSession
import app.n_zik.android.components.ui.CollectionSmartShuffle
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon

internal data class HomeArtistTrackActions(
    val hasPlaybackTargets: () -> Boolean,
    val hasPlaylistTargets: Boolean,
    val shuffle: SongShuffler,
    val smartShuffle: CollectionSmartShuffle,
    val playNext: MenuIcon,
    val enqueue: MenuIcon,
    val addToPlaylist: PlaylistsMenu,
    val exportDialog: ExportSongsToCSVDialog,
)

@UnstableApi
@Composable
internal fun rememberHomeArtistTrackActions(
    context: Context,
    preview: ThemePreviewSession?,
    gridReady: Boolean,
    groups: Set<String>?,
    artistType: ArtistsType,
    itemsOnDisplay: List<Artist>,
    actionTargets: () -> List<Artist>,
    itemSelector: ItemSelector<Artist>,
    binder: PlayerServiceModern.Binder?,
    menuState: MenuState,
    navController: NavController,
): HomeArtistTrackActions {
    val trackCounts by remember(preview) {
        if (preview == null) Database.songArtistMapTable.observeNonDeviceSongCounts() else flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)
    val collectionIdsWithTracks = remember(trackCounts) { trackCounts.mapTo(hashSetOf()) { it.id } }
    val hasTrackTargets = {
        hasHomeLibraryGroupTracks(
            actionTargets().asSequence().map(Artist::id), collectionIdsWithTracks, groups.orEmpty(), ::isDeviceArtistId,
        )
    }
    val hasPlaybackTargets = { gridReady && preview == null && binder != null && hasTrackTargets() }
    val action = rememberHomeSongAction("HomeArtist") {
        if (!gridReady || preview != null) return@rememberHomeSongAction null
        val eligibleIds = actionTargets().map { it.id }
        if (itemSelector.isActive && eligibleIds.isEmpty()) return@rememberHomeSongAction null
        val load: suspend () -> List<Song> = {
            loadHomeLibraryGroupSongs(eligibleIds, Database.songArtistMapTable::songsForHomeArtists, ::isDeviceArtistId) {
                context.scanDeviceLibrary().artistSongIds
            }
        }
        load
    }
    val smartShuffle = rememberCollectionSmartShuffle(
        key = itemsOnDisplay,
        enabled = gridReady && artistType != ArtistsType.OnDevice && preview == null &&
            itemsOnDisplay.any { !isDeviceArtistId(it.id) && it.id in collectionIdsWithTracks },
        actionEnabled = !itemSelector.isActive && binder != null,
        loadSource = { action.snapshot()?.invoke().orEmpty() },
    )
    val shuffle = SongShuffler.deferredMediaItems {
        val includeRecommendations = !itemSelector.isActive
        val load = action.snapshot()?.let { load -> suspend { load()?.map(Song::asMediaItem) } }
        load?.let { suspend { it()?.let { tracks -> if (includeRecommendations) smartShuffle.mix(tracks) else tracks } } }
    }
    fun queueSelection(playNext: Boolean) {
        val player = binder?.player ?: return
        val load = action.snapshot() ?: return
        val endSelection = itemSelector.captureSelectionCompletion()
        val menuKey = menuState.transitionKey
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            val queued = queueHomeCollection(
                load = { withContext(NzikDispatchers.DATA) { load()?.map(Song::asMediaItem) } },
            ) { items ->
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
        captureMediaItems = {
            action.snapshot()?.let { load -> { load()?.map { it.asMediaItem } } }
        },
        onFailure = { error, preview ->
            Timber.tag("HomeArtist").e(error, "Failed to add songs to playlist ${preview.playlist.name}")
        },
        itemSelector = itemSelector,
        localDestinationsOnly = actionTargets().any { isDeviceArtistId(it.id) },
    )
    val exportDialog = ExportSongsToCSVDialog.deferred(
        "Artists",
        action::snapshot,
        selectionActive = { itemSelector.isActive },
    )
    val hasPlaylistTargets = hasTrackTargets()
    return HomeArtistTrackActions(
        hasPlaybackTargets, hasPlaylistTargets, shuffle, smartShuffle, playNext, enqueue,
        addToPlaylist, exportDialog,
    )
}
