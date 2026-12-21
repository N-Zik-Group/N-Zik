@file:JvmName("OnlinePlaylistItemMenuKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.library.playlists.menu.online

import kotlinx.coroutines.CancellationException
import app.n_zik.android.data.database.Database
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.feature.library.playlists.actions.seedImportedPlaylistSource

internal suspend fun Database.importOnlinePlaylist(
    playlist: Playlist,
    songs: List<Song>,
    requestAllowed: () -> Boolean = { true },
): Long {
    val importSongs = songs.distinctBy(Song::id)
    require(importSongs.isNotEmpty())
    var importedId = 0L
    transaction {
        if (!requestAllowed()) throw CancellationException("The playlist import scope changed")
        val playlistId = playlistTable.insert(playlist)
        check(playlistId > 0) { "Online playlist could not be inserted" }
        importSongs.forEachIndexed { index, song ->
            insertIgnore(song.asMediaItem)
            songPlaylistMapTable.mapAtPosition(song.id, playlistId, index)
        }
        seedImportedPlaylistSource(playlist.copy(id = playlistId), importSongs)
        if (!requestAllowed()) throw CancellationException("The playlist import scope changed")
        importedId = playlistId
    }
    return importedId
}
