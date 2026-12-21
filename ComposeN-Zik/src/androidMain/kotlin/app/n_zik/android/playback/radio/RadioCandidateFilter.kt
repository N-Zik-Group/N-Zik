package app.n_zik.android.playback.radio

import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.first
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.playback.utils.Shuffler

private const val DISCOVER_QUERY_CHUNK_SIZE = 900

internal suspend fun filterRadioCandidates(
    items: List<MediaItem>,
    currentQueueIds: Set<String>,
    discoverEnabled: () -> Boolean,
    readPreferences: () -> SharedPreferences,
    shuffle: Boolean,
): List<MediaItem> {
    // Deduplicate
    var filtered = items.filter { it.mediaId !in currentQueueIds }

    // Apply Discover Filter (remove known songs)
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

    // Apply Dislike Filter
    val preferences = readPreferences()
    val excludeDislikedSongs = preferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
    if (excludeDislikedSongs.isEnabled) {
        val dislikedSongIds = Database.songTable.getAllDislikedIds()
        if (dislikedSongIds.isNotEmpty()) {
            filtered = filtered.filter { !dislikedSongIds.contains(it.mediaId) }
        }
    }

    val excludeDislikedArtists = preferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
    if (excludeDislikedArtists.isEnabled) {
        val dislikedArtistSongIds = Database.songTable.getSongsByDislikedArtists()
        if (dislikedArtistSongIds.isNotEmpty()) {
            filtered = filtered.filter { !dislikedArtistSongIds.contains(it.mediaId) }
        }
    }

    val excludeDislikedAlbums = preferences.getString(excludeDislikedAlbumsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
    if (excludeDislikedAlbums.isEnabled) {
        val dislikedAlbumSongIds = Database.songTable.getSongsByDislikedAlbums()
        if (dislikedAlbumSongIds.isNotEmpty()) {
            filtered = filtered.filter { !dislikedAlbumSongIds.contains(it.mediaId) }
        }
    }

    return if (shuffle) Shuffler.shuffle(filtered) else filtered
}
