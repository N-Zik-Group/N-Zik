package app.n_zik.android.feature.library.playlists.actions

import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.first
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.PlaylistAddResult
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.design.helpers.toast.Toaster

suspend fun addToYtPlaylist(localPlaylistId: Long, position: Int, ytplaylistId: String, mediaItems: List<MediaItem>) {
    val confirmed = Database.playlistTable.findById(localPlaylistId).first()
        ?.takeIf { it.browseId?.let(::cleanPrefix) == cleanPrefix(ytplaylistId) }
    val result = if (confirmed != null) addPlaylistItemsFromMenu(confirmed, mediaItems)
        else PlaylistAddResult.Unavailable
    when (result) {
        PlaylistAddResult.Added -> Toaster.done()
        PlaylistAddResult.AlreadyPresent -> Toaster.i(R.string.playlist_contains_song)
        PlaylistAddResult.Empty -> Toaster.w(R.string.player_no_song_found)
        PlaylistAddResult.Unavailable -> Toaster.w(R.string.playlist_add_destination_unavailable)
        null -> Unit
    }
}
