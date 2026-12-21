package app.n_zik.android.feature.library.albums.screen.selection

import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.queueMediaItemsOffMain
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.core.media.withPlaybackAlbum

@UnstableApi
internal class AlbumSelectionActions(
    private val itemSelector: ItemSelector<Song>,
    private val visibleSongs: List<Song>,
    private val browseId: String,
    private val album: Album?,
    private val coroutineScope: CoroutineScope,
    private val currentBinder: () -> PlayerServiceModern.Binder?,
) {
    fun getSongs() = itemSelector.actionTargets(visibleSongs, Song::id, Song::id, selectionOrder = true)
    fun hasSelection() = getSongs().isNotEmpty()
    fun albumMediaItem(song: Song) = song.asMediaItem.withPlaybackAlbum(browseId, album?.cleanTitle())
        .withHistorySource("album", browseId, album?.cleanTitle(), album?.thumbnailUrl)

    fun queueSelection(playNext: Boolean) {
        if (currentBinder() == null) return
        val songsToAdd = getSongs().ifEmpty { return }
        val finishQueueEdit = itemSelector.captureQueueEditCompletion()
        coroutineScope.launch {
            val mediaItems = withContext(NzikDispatchers.DATA) { songsToAdd.map(::albumMediaItem) }
            if (queueMediaItemsOffMain(mediaItems, appContext(), playNext) { currentBinder()?.player }) finishQueueEdit()
        }
    }
}
