package app.n_zik.android.playback.utils

import android.content.SharedPreferences
import androidx.media3.common.MediaItem

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.options.DislikeMode

// Stay below the SQLite parameter limit. A full-library selection still costs
// at most one query per enabled category, regardless of the queue length.
internal const val DISLIKE_CANDIDATE_LIMIT = 500

internal suspend fun collectDislikedIds(
    items: List<MediaItem>,
    songs: Boolean,
    artists: Boolean,
    albums: Boolean,
    excluded: MutableSet<String>,
) {
    if (items.isEmpty() || !(songs || artists || albums)) return
    val ids = if (items.size <= DISLIKE_CANDIDATE_LIMIT) {
        items.mapTo(LinkedHashSet(items.size)) { it.mediaId }.toList()
    } else null
    val table = Database.songTable
    if (songs) excluded += if (ids == null) table.getAllDislikedIds() else table.dislikedSongIdsAmong(ids)
    if (artists) excluded += if (ids == null) table.getSongsByDislikedArtists() else table.songIdsByDislikedArtistsAmong(ids)
    if (albums) excluded += if (ids == null) table.getSongsByDislikedAlbums() else table.songIdsByDislikedAlbumsAmong(ids)
}

/** Keeps eligible occurrences in request order for both radio and shuffle. */
internal suspend fun filterDislikedItems(
    items: List<MediaItem>,
    preferences: SharedPreferences,
): List<MediaItem> {
    fun enabled(key: String) =
        preferences.getString(key, DislikeMode.Enabled.name) != DislikeMode.Disabled.name

    val excluded = HashSet<String>()
    collectDislikedIds(
        items,
        enabled(excludeDislikedSongsKey),
        enabled(excludeDislikedArtistsKey),
        enabled(excludeDislikedAlbumsKey),
        excluded,
    )
    return if (excluded.isEmpty()) items else items.filterNot { it.mediaId in excluded }
}
