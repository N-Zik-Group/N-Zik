package app.n_zik.android.playback.utils

import android.content.SharedPreferences
import androidx.media3.common.MediaItem

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.options.DislikeMode

/** Keeps eligible occurrences in request order for both radio and shuffle. */
internal suspend fun filterDislikedItems(
    items: List<MediaItem>,
    preferences: SharedPreferences,
): List<MediaItem> {
    fun enabled(key: String) =
        preferences.getString(key, DislikeMode.Enabled.name) != DislikeMode.Disabled.name

    val excluded = HashSet<String>()
    if (enabled(excludeDislikedSongsKey)) excluded += Database.songTable.getAllDislikedIds()
    if (enabled(excludeDislikedArtistsKey)) excluded += Database.songTable.getSongsByDislikedArtists()
    if (enabled(excludeDislikedAlbumsKey)) excluded += Database.songTable.getSongsByDislikedAlbums()
    return if (excluded.isEmpty()) items else items.filterNot { it.mediaId in excluded }
}
