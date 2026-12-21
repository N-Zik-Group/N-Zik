package app.n_zik.android.core.database

import android.content.Context

import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.models.HistoryAddition
import app.n_zik.android.models.Song
import app.n_zik.android.core.settings.pauseListenHistoryKey
import app.n_zik.android.core.settings.preferences

internal suspend fun Database.recordFavoriteAddition(context: Context, id: String) {
    if (context.preferences.getBoolean(pauseListenHistoryKey, false)) return
    val timestamp = songTable.getLikedAt(id)?.takeIf { it > 0 } ?: return
    eventTable.insertAdditions(listOf(HistoryAddition(songId = id, timestamp = timestamp, sourceType = "favorites")))
}

internal suspend fun Database.recordPlaylistAdditions(playlistId: Long, name: String, songs: List<Song>) {
    if (appContext().preferences.getBoolean(pauseListenHistoryKey, false)) return
    val now = System.currentTimeMillis()
    eventTable.insertAdditions(songs.map {
        HistoryAddition(
            songId = it.id,
            timestamp = now,
            sourceType = "playlist",
            sourceId = playlistId.toString(),
            sourceTitle = name,
        )
    })
}
