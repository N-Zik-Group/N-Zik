package app.n_zik.android.feature.library.playlists.screen.tracks

import app.n_zik.android.design.menu.state.menuAllowsTrack
import app.n_zik.android.feature.search.components.bar.matchesCollectionSearch
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.CollectionTrackRow
import app.n_zik.android.design.collection.collectionTrackRows
import app.n_zik.android.models.Song
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.innertube.Innertube

internal data class PlaylistDisplayRow(
    val source: CollectionTrackRow<Innertube.SongItem>,
    val song: Song,
    val occurrence: Int,
) {
    val key: String get() = source.key { "playlist-track:$occurrence:${it.key}" }
}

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
    val counts = mutableMapOf<String, Int>()
    return collectionTrackRows(filteredSongs, matchingRecommendations).map { row ->
        val incoming = row.recommendation ?: requireNotNull(row.original).value.asSong
        val occurrence = row.original?.value?.key?.let { id ->
            counts.getOrDefault(id, 0).also { counts[id] = it + 1 }
        } ?: 0
        PlaylistDisplayRow(row, displaySong(incoming), occurrence)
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
    occurrence: Int = 0,
): Pair<List<Innertube.SongItem>, Int>? {
    val playableSongs = if (dislikedSongs.isEmpty()) this else filter { it.key !in dislikedSongs }
    var remaining = occurrence
    val index = playableSongs.indexOfFirst { it.key == clickedKey && remaining-- == 0 }
    return if (index >= 0) playableSongs to index else null
}
