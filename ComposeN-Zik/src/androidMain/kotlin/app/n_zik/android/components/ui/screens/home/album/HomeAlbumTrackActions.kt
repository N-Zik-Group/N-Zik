package app.n_zik.android.components.ui.screens.home.album

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import app.n_zik.android.components.settings.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.ondevice.isDeviceAlbumId
import app.n_zik.android.core.ondevice.scanDeviceLibrary
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.media.withHistorySource
import app.n_zik.android.utils.media.withPlaybackAlbum
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import app.n_zik.android.components.ui.screens.home.screen.HomeSongAction
import app.n_zik.android.components.ui.screens.home.screen.hasHomeLibraryGroupTracks
import app.n_zik.android.components.ui.screens.home.screen.loadHomeLibraryGroupItems
import app.n_zik.android.components.ui.screens.home.screen.rememberHomeSongAction

internal data class HomeAlbumTrackActions(
    val hasTrackTargets: () -> Boolean,
    val action: HomeSongAction<Pair<Song, Album>>,
    val captureMediaItems: () -> (suspend () -> List<MediaItem>?)?,
    val collectionIdsWithTracks: Set<String>,
)

@Composable
internal fun rememberHomeAlbumTrackActions(
    context: Context,
    preview: ThemePreviewSession?,
    gridReady: Boolean,
    groups: Set<String>?,
    actionTargets: () -> List<Album>,
    selectionActive: () -> Boolean,
): HomeAlbumTrackActions {
    val trackCounts by remember(preview) {
        if (preview == null) Database.songAlbumMapTable.observeNonDeviceSongCounts() else flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)
    val collectionIdsWithTracks = remember(trackCounts) { trackCounts.mapTo(hashSetOf()) { it.id } }
    val currentAvailability by rememberUpdatedState {
        hasHomeLibraryGroupTracks(
            actionTargets().asSequence().map(Album::id), collectionIdsWithTracks, groups.orEmpty(), ::isDeviceAlbumId,
        )
    }
    val hasTrackTargets = remember { { currentAvailability() } }
    val action = rememberHomeSongAction("HomeAlbum") {
        if (!gridReady || preview != null) return@rememberHomeSongAction null
        val targets = actionTargets()
        val eligibleIds = targets.map { it.id }
        val albumsById = targets.associateBy(Album::id)
        if (selectionActive() && eligibleIds.isEmpty()) return@rememberHomeSongAction null
        val load: suspend () -> List<Pair<Song, Album>> = {
            loadHomeLibraryGroupItems(
                eligibleIds,
                Database.songAlbumMapTable::songsForHomeAlbums,
                ::isDeviceAlbumId,
                loadDeviceGroups = { context.scanDeviceLibrary().albumSongIds },
            ) { albumId, song ->
                song to albumsById.getValue(albumId)
            }
        }
        load
    }
    val captureMediaItems = {
        action.snapshot()?.let { load ->
            suspend {
                withContext(NzikDispatchers.DATA) {
                    load()?.map { (song, album) ->
                        val item = song.asMediaItem.withHistorySource("album", album.id, album.cleanTitle(), album.thumbnailUrl)
                        if (isDeviceAlbumId(album.id)) item else item.withPlaybackAlbum(album.id, album.cleanTitle())
                    }
                }
            }
        }
    }
    return HomeAlbumTrackActions(hasTrackTargets, action, captureMediaItems, collectionIdsWithTracks)
}
