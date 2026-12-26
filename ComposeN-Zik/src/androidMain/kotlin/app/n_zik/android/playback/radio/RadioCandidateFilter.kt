package app.n_zik.android.playback.radio

import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.first
import app.n_zik.android.data.database.Database
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.playback.utils.filterDislikedItems

private const val DISCOVER_QUERY_CHUNK_SIZE = 900

internal suspend fun filterRadioCandidates(
    items: List<MediaItem>,
    currentQueueIds: Set<String>,
    discoverEnabled: () -> Boolean,
    readPreferences: () -> SharedPreferences,
    shuffle: Boolean,
): List<MediaItem> {
    var filtered = items.filter { it.mediaId !in currentQueueIds }

    if (discoverEnabled()) {
        val knownIds = HashSet<String>()
        val candidateIds = filtered.map { it.mediaId }.distinct()
        for (ids in candidateIds.chunked(DISCOVER_QUERY_CHUNK_SIZE)) {
            knownIds += Database.songPlaylistMapTable.songsInPlaylists(ids).first()
            val remainingIds = ids.filterNot { it in knownIds }
            if (remainingIds.isNotEmpty()) {
                knownIds += Database.songTable.findLikedIdsDirect(remainingIds)
            }
        }
        filtered = filtered.filterNot { it.mediaId in knownIds }
    }

    val eligible = filterDislikedItems(filtered, readPreferences())
    return if (shuffle) Shuffler.shuffle(eligible) else eligible
}
