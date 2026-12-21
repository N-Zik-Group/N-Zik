package app.n_zik.android.feature.library.playlists.local.screen.tracks

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.first
import sh.calvin.reorderable.rememberReorderableLazyListState
import app.n_zik.android.data.database.Database
import app.n_zik.android.models.Song

@Composable
internal fun rememberLocalPlaylistReordering(
    lazyListState: LazyListState,
    playlistId: Long,
    canReorderTracks: () -> Boolean,
    getQuery: () -> String,
    isProjectionReady: Boolean,
    getItemsOnDisplay: () -> List<Song>,
    onItemsOnDisplayChanged: (List<Song>) -> Unit,
) = rememberReorderableLazyListState(
    lazyListState = lazyListState
) { from, to ->
    if (!canReorderTracks() || getQuery().isNotBlank() || !isProjectionReady) {
        return@rememberReorderableLazyListState
    }
    val mutableItems = getItemsOnDisplay().toMutableList()
    val fromIndex = mutableItems.indexOfFirst { it.id == from.key }
    val toIndex = mutableItems.indexOfFirst { it.id == to.key }

    if (fromIndex != -1 && toIndex != -1) {
        val movedSong = mutableItems.removeAt( fromIndex )
        mutableItems.add( toIndex, movedSong )
        onItemsOnDisplayChanged(mutableItems)

        val visibleSongIds = mutableItems.map(Song::id)
        Database.asyncTransaction {
            transaction {
                if (!playlistTable.findById(playlistId).first().allowsTrackReorder()) return@transaction
                val mappings = songPlaylistMapTable.mappingsByPosition(playlistId)
                val changes = reorderVisiblePlaylistMappings(mappings, visibleSongIds)
                if (changes.isNotEmpty()) {
                    songPlaylistMapTable.updateReplace(changes)
                }
            }
        }
    }
}
