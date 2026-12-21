package app.n_zik.android.ui.screens.playlist.tracks

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import app.n_zik.android.components.menu.state.menuSongRows
import app.n_zik.android.components.ui.collection.CollectionSmartShuffle
import app.n_zik.android.core.database.Database
import app.n_zik.android.models.Song
import app.n_zik.android.utils.media.cleaned
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.player.playPreparedCollection
import app.n_zik.android.utils.player.positionedQueueRemainder
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.PlaylistPage

internal suspend fun PlaylistPage?.playlistQueueRows(
    query: String,
    parentalControlEnabled: Boolean,
    dislikedSongs: Set<String>,
): List<Innertube.SongItem> {
    val unknownRatings = this?.songsRatingUnknownIds.orEmpty()
    val songs = this?.songs.orEmpty()
        .filterNot { it.key in dislikedSongs || parentalControlEnabled && it.key in unknownRatings }
    val stored = if (query.isBlank() && !parentalControlEnabled) emptyMap() else withContext(NzikDispatchers.DATA) {
        menuSongRows(songs.map(Innertube.SongItem::key), Database.songTable::findByIds).first().associateBy(Song::id)
    }
    return songs.parentallyAllowedPlaylistTracks(stored, parentalControlEnabled).applyFilter(query, stored).orEmpty()
}

/** Starts the selected item before catalogue loading or conversion of the queue. */
@UnstableApi
internal suspend fun Player.playPlaylistRow(
    selected: Innertube.SongItem,
    playbackItem: (Innertube.SongItem) -> MediaItem,
    occurrence: Int,
    remainder: suspend () -> Pair<List<Innertube.SongItem>, CollectionSmartShuffle>,
    maxQueueSize: Int?,
    canApply: () -> Boolean,
) = playPreparedCollection(playbackItem(selected), canApply) { startedId ->
    val (tracks, smartShuffle) = remainder()
    val index = tracks.playlistSongPlayback(selected.key, emptySet(), occurrence)?.second ?: -1
    val (items, position) = smartShuffle.mixPlayback(tracks.map(playbackItem), index)
    val rows = items.map { it.cleaned }
    positionedQueueRemainder(rows, position.takeIf { rows.getOrNull(it)?.mediaId == startedId } ?: -1, maxQueueSize)
}
