package app.n_zik.android.ui.screens.playlist

import app.n_zik.android.components.menu.menuAllowsTrack
import app.n_zik.android.components.search.matchesCollectionSearch
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.components.ui.CollectionSmartShuffle
import app.n_zik.android.components.ui.CollectionTrackRow
import app.n_zik.android.components.ui.collectionTrackRows
import app.n_zik.android.models.Song
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.durationTextToMillis
import app.n_zik.innertube.Innertube

internal data class PlaylistDisplayRow(val source: CollectionTrackRow<Innertube.SongItem>, val song: Song)

internal fun playlistDisplayRows(
    filteredSongs: List<Innertube.SongItem>,
    recommendations: List<Song>,
    query: String,
    storedSongs: Map<String, Song>,
): List<PlaylistDisplayRow> {
    fun displaySong(song: Song) = resolveSongDisplayMetadata(song, storedSongs[song.id])
    val matchingRecommendations = if (query.isBlank()) recommendations else recommendations.filter {
        displaySong(it).matchesCollectionSearch(query)
    }
    return collectionTrackRows(filteredSongs, matchingRecommendations).map { row ->
        val incoming = row.recommendation ?: requireNotNull(row.original).value.asSong
        PlaylistDisplayRow(row, displaySong(incoming))
    }
}

internal fun CollectionSmartShuffle.forPlaylistPlayback(
    rows: List<PlaylistDisplayRow>,
    query: String,
): CollectionSmartShuffle {
    if (query.isBlank()) return this
    val visibleIds = rows.mapNotNull { it.source.recommendation?.id }.toSet()
    return withRecommendations(recommendations.filter { it.id in visibleIds })
}

internal fun List<PlaylistDisplayRow>.visiblePlaylistDuration(): Long =
    sumOf { durationTextToMillis(it.song.durationText.orEmpty()) }

internal fun List<PlaylistDisplayRow>.visibleRecommendationCount(): Int =
    count { it.source.recommendation != null }

internal fun List<Innertube.SongItem>.parentallyAllowedPlaylistTracks(
    storedSongs: Map<String, Song>,
    parentalControlEnabled: Boolean,
): List<Innertube.SongItem> = if (!parentalControlEnabled) this else filter { item ->
    !item.explicit && menuAllowsTrack(resolveSongDisplayMetadata(item.asSong, storedSongs[item.key]).title, true)
}

/** Filters the full playlist so successive search queries do not narrow prior results. */
internal fun List<Innertube.SongItem>?.applyFilter(
    filter: String?,
    storedSongs: Map<String, Song> = emptyMap(),
): List<Innertube.SongItem>? {
    if (this == null || filter.isNullOrBlank()) return this
    return filter { songItem ->
        resolveSongDisplayMetadata(songItem.asSong, storedSongs[songItem.key]).matchesCollectionSearch(filter) ||
            songItem.album?.name.orEmpty().contains(filter, ignoreCase = true)
    }
}

internal fun List<Innertube.SongItem>.playlistSongPlayback(
    clickedKey: String,
    dislikedSongs: Collection<String>,
): Pair<List<Innertube.SongItem>, Int>? {
    val playableSongs = filter { it.key !in dislikedSongs }
    val index = playableSongs.indexOfFirst { it.key == clickedKey }
    return if (index >= 0) playableSongs to index else null
}
