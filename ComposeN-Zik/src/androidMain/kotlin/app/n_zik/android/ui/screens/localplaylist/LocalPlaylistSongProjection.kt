package app.n_zik.android.ui.screens.localplaylist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.hasExplicitPrefix
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongPlaylistMap
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.utils.durationTextToMillis

internal data class LocalPlaylistSummary(val songCount: Int, val durationMs: Long, val recommendationCount: Int)

internal fun List<Song>.needsLoadingPlaceholders(projectionReady: Boolean): Boolean =
    isEmpty() && !projectionReady

internal fun List<Song>.visiblePlaylistSummary(recommendations: Set<String>) = LocalPlaylistSummary(
    songCount = size,
    durationMs = sumOf { durationTextToMillis(it.durationText.orEmpty()) },
    recommendationCount = count { it.id in recommendations },
)

/** Publishes fresh rows in the same composition as their actions and keeps drag order until the source changes. */
@Composable
internal fun rememberLocalPlaylistRows(
    projected: List<Song>?,
    retained: MutableState<List<Song>>,
): MutableState<List<Song>> {
    val rows = remember(projected, retained) { mutableStateOf(projected ?: retained.value) }
    if (projected != null) SideEffect { retained.value = rows.value }
    return rows
}

internal fun projectLocalPlaylistSongs(
    songs: List<Song>,
    recommendations: Map<Song, Int>,
    query: String,
    onDeviceOnly: Boolean,
    parentalControlEnabled: Boolean,
): List<Song> {
    val ordered = if (onDeviceOnly || recommendations.isEmpty()) {
        songs
    } else {
        val withRecommendations = songs.toMutableList()
        val seenIds = songs.mapTo(HashSet(), Song::id)
        for ((song, position) in recommendations) {
            if (seenIds.add(song.id)) {
                withRecommendations.add(position.coerceIn(0, withRecommendations.size), song)
            }
        }
        withRecommendations
    }

    return ordered.distinctBy(Song::id).filter { song ->
        (!onDeviceOnly || song.isLocal) &&
            (!parentalControlEnabled || !song.title.hasExplicitPrefix()) &&
            (song.cleanTitle().contains(query, ignoreCase = true) ||
                song.cleanArtistsText().contains(query, ignoreCase = true))
    }
}

internal fun Playlist?.allowsTrackReorder(): Boolean = this != null && !RewindPlaylists.isReservedName(name)

/** Assigns the requested order to its existing slots, leaving hidden entries at their positions. */
internal fun reorderVisiblePlaylistMappings(
    mappings: List<SongPlaylistMap>,
    visibleSongIds: List<String>,
): List<SongPlaylistMap> {
    val mappingsById = mappings.associateBy(SongPlaylistMap::songId)
    val visibleMappings = visibleSongIds.distinct().mapNotNull(mappingsById::get)
    val slots = visibleMappings.map(SongPlaylistMap::position).sorted()
    return visibleMappings.mapIndexedNotNull { index, mapping ->
        val slot = slots[index]
        mapping.copy(position = slot).takeIf { slot != mapping.position }
    }
}
