package app.n_zik.android.feature.home.screen.songs

import app.n_zik.android.data.ondevice.groupByDeviceAvailability
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

internal fun BuiltInPlaylist.hasSongOriginFilter(youtubeSyncEnabled: Boolean): Boolean =
    youtubeSyncEnabled && (this == BuiltInPlaylist.Favorites || this == BuiltInPlaylist.Disliked)

internal fun BuiltInPlaylist.includesDeviceLibrarySongs(): Boolean = when (this) {
    BuiltInPlaylist.All, BuiltInPlaylist.Favorites, BuiltInPlaylist.Disliked, BuiltInPlaylist.Top, BuiltInPlaylist.History -> true
    BuiltInPlaylist.Downloaded, BuiltInPlaylist.Offline, BuiltInPlaylist.OnDevice -> false
}

internal fun Flow<List<Song>>.filterCompletedDownloads(completedIds: Flow<Set<String>>): Flow<List<Song>> =
    combine(completedIds) { songs, ids -> songs.filter { it.id in ids } }

internal fun projectHomeLibrarySongs(songs: List<Song>, deviceSongIds: Set<String>, excludeHidden: Boolean = false): List<Song> =
    songs.filter { song ->
        if (song.isLocal) song.id in deviceSongIds
        else !excludeHidden || song.totalPlayTimeMs >= 1L
    }

internal data class HomeSongsBaseInput(
    val items: List<Song>,
    val recommendationsEnabled: Boolean,
    val recommendations: Map<Song, Int>,
    val parentalControlEnabled: Boolean,
    val deviceSortOrder: SortOrder? = null,
)

internal suspend fun projectHomeSongsBase(input: HomeSongsBaseInput): List<Song> =
    withContext(NzikDispatchers.DATA) {
        val context = currentCoroutineContext()
        val ordered = input.items.toMutableList()
        if (input.recommendationsEnabled) {
            input.recommendations.forEach { (song, position) ->
                context.ensureActive()
                ordered.add(position.coerceIn(0, ordered.size), song)
            }
        }
        val seenIds = HashSet<String>()
        val visible = ordered.filter { song ->
            context.ensureActive()
            seenIds.add(song.id) && (!input.parentalControlEnabled || !song.title.isExplicitPlaybackTitle())
        }
        val order = input.deviceSortOrder ?: return@withContext visible
        // The library input has already been reconciled with the current device scan.
        val deviceIds = input.items.filter(Song::isLocal).mapTo(HashSet(), Song::id)
        visible.groupByDeviceAvailability(order) { it.id in deviceIds }
    }

internal suspend fun searchHomeSongs(items: List<Song>, query: String): List<Song> {
    if (query.isEmpty()) return items
    return withContext(NzikDispatchers.DATA) {
        val context = currentCoroutineContext()
        items.filter { song ->
            context.ensureActive()
            song.cleanTitle().contains(query, true) || song.cleanArtistsText().contains(query, true)
        }
    }
}
