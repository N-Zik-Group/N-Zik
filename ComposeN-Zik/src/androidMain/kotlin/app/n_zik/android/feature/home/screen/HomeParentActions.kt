package app.n_zik.android.feature.home.screen

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.tables.HomeParentSong
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.menu.actions.Enqueue
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.addNextOffMain
import app.n_zik.android.playback.controls.enqueueOffMain
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal

internal suspend fun <Id> loadHomeParentSongs(
    ids: List<Id>,
    load: suspend (List<Id>) -> List<HomeParentSong>,
    include: (Id, Song) -> Boolean = { _, _ -> true },
): List<Song> = loadHomeParentItems(ids, load, include) { _, song -> song }

internal suspend fun <Id, T> loadHomeParentItems(
    ids: List<Id>,
    load: suspend (List<Id>) -> List<HomeParentSong>,
    include: (Id, Song) -> Boolean,
    map: (Id, Song) -> T,
): List<T> = withContext(NzikDispatchers.DATA) {
    val seen = HashSet<String>()
    buildList {
        for (chunk in ids.chunked(500)) {
            val byParent = load(chunk).groupBy(HomeParentSong::parentId)
            for (id in chunk) {
                for (row in byParent[id.toString()].orEmpty()) {
                    if (include(id, row.song) && seen.add(row.song.id)) add(map(id, row.song))
                }
            }
        }
    }
}

internal fun hasHomeLibraryGroupTracks(
    ids: Sequence<String>,
    nonDeviceGroupsWithTracks: Set<String>,
    deviceGroupsWithTracks: Set<String>,
    isDeviceGroup: (String) -> Boolean,
): Boolean = ids.any { id ->
    if (isDeviceGroup(id)) id in deviceGroupsWithTracks else id in nonDeviceGroupsWithTracks
}

internal suspend fun <T> loadHomeLibraryGroupItems(
    ids: List<String>,
    load: suspend (List<String>) -> List<HomeParentSong>,
    isDeviceGroup: (String) -> Boolean,
    loadDeviceGroups: suspend () -> Map<String, Set<String>>,
    map: (String, Song) -> T,
): List<T> {
    val deviceGroups = if (ids.any(isDeviceGroup)) loadDeviceGroups() else emptyMap()
    return loadHomeParentItems(ids, load, include = { id, song ->
        if (isDeviceGroup(id)) song.isLocal && song.id in deviceGroups[id].orEmpty()
        else !song.isLocal
    }, map = map)
}

internal class HomeSongAction<T>(
    private val tag: String,
    private val capture: () -> (suspend () -> List<T>)?,
) {
    fun snapshot(): (suspend () -> List<T>?)? {
        val load = capture() ?: return null
        return {
            try {
                load()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.tag(tag).e(error, "Failed to load songs for Home action")
                Toaster.e(R.string.common_load_failed)
                null
            }
        }
    }
}

internal suspend fun queueHomeCollection(
    load: suspend () -> List<MediaItem>?,
    enqueue: suspend (List<MediaItem>) -> Boolean,
): Boolean {
    val items = load() ?: return false
    if (items.isEmpty()) {
        Toaster.i(R.string.player_no_song_found)
        return false
    }
    return enqueue(items)
}

@Composable
internal fun <T> rememberHomeSongAction(
    tag: String,
    capture: () -> (suspend () -> List<T>)?,
): HomeSongAction<T> {
    val latest = rememberUpdatedState(capture)
    return remember(tag) { HomeSongAction(tag) { latest.value() } }
}

@UnstableApi
internal data class HomeCollectionPlaybackActions(
    val shuffle: SongShuffler,
    val playNext: MenuIcon,
    val enqueue: MenuIcon,
)

/** Capture the selection before loading. A later selection change cannot add recommendations. */
internal fun captureHomeShuffle(
    selectionActive: Boolean,
    capture: () -> (suspend () -> List<MediaItem>?)?,
    mix: (List<MediaItem>) -> List<MediaItem>,
): (suspend () -> List<MediaItem>?)? {
    val load = capture() ?: return null
    if (selectionActive) return load
    return { load()?.let(mix) }
}

/** Queue a snapshot and close only the menu that initiated the successful edit. */
@UnstableApi
@Composable
internal fun homeCollectionPlaybackActions(
    context: Context,
    binder: PlayerServiceModern.Binder?,
    menuState: MenuState,
    itemSelector: ItemSelector<*>,
    smartShuffle: CollectionSmartShuffle,
    captureMediaItems: () -> (suspend () -> List<MediaItem>?)?,
): HomeCollectionPlaybackActions {
    val shuffle = SongShuffler.deferredMediaItems {
        captureHomeShuffle(itemSelector.isActive, captureMediaItems, smartShuffle::mix)
    }
    fun queueSelection(playNext: Boolean) {
        val player = binder?.player ?: return
        val load = captureMediaItems() ?: return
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
    return HomeCollectionPlaybackActions(
        shuffle = shuffle,
        playNext = PlayNext(dismissOnClick = false) { queueSelection(playNext = true) },
        enqueue = Enqueue(dismissOnClick = false) { queueSelection(playNext = false) },
    )
}
