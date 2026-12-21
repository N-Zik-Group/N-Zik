package app.n_zik.android.components.podcast

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

import app.n_zik.android.R
import app.n_zik.android.components.menu.playlist.PlaylistOwner
import app.n_zik.android.components.menu.playlist.withSourcePlaylistOwner
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.isPodcastBrowseId
import app.n_zik.android.core.rewind.RewindPlaylists.portablePlaylistName
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.models.Playlist
import app.n_zik.android.utils.coroutines.NzikDispatchers

internal enum class PodcastBookmarkOperation { Create, Remove, ExistingImport }

/** Editable imports and ordinary remote-library entries keep their existing workflows. */
internal fun podcastBookmarkOperation(existing: Playlist?): PodcastBookmarkOperation = when {
    existing == null -> PodcastBookmarkOperation.Create
    !existing.isEditable && (!existing.isYoutubePlaylist || isPodcastBrowseId(existing.browseId)) ->
        PodcastBookmarkOperation.Remove
    else -> PodcastBookmarkOperation.ExistingImport
}

internal val PodcastBookmarkOperation.actionLabel: Int
    get() = when (this) {
        PodcastBookmarkOperation.Create -> R.string.library_action_bookmark
        PodcastBookmarkOperation.Remove -> R.string.library_action_remove_bookmark
        PodcastBookmarkOperation.ExistingImport -> R.string.playlist_action_import
    }

/** Podcast browse IDs (including MPSP...) are not playlist IDs: keep them verbatim and local. */
internal fun podcastBookmarkPlaylist(browseId: String, title: String, owner: PlaylistOwner? = null): Playlist =
    Playlist(name = title, browseId = browseId, isEditable = false, isYoutubePlaylist = false)
        .withSourcePlaylistOwner(owner)

/** Both the podcast page and search menu update the same exact browse-ID snapshot. */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun togglePodcastBookmark(
    browseId: String,
    title: String,
    episodes: List<MediaItem>,
    owner: PlaylistOwner? = null,
): PodcastBookmarkOperation = withContext(NzikDispatchers.DATA) {
    var operation = PodcastBookmarkOperation.Create
    Database.transaction {
        val latest = playlistTable.findByBrowseId(browseId).first()
        operation = podcastBookmarkOperation(latest)
        when (operation) {
            PodcastBookmarkOperation.Create -> {
                val playlist = podcastBookmarkPlaylist(browseId, appContext().portablePlaylistName(title), owner)
                // mapIgnore intentionally skips an empty track list.
                if (episodes.isEmpty()) playlistTable.insert(playlist)
                else mapIgnore(playlist, *episodes.toTypedArray())
            }
            PodcastBookmarkOperation.Remove -> latest?.let { playlistTable.delete(it) }
            PodcastBookmarkOperation.ExistingImport -> Unit
        }
    }
    operation
}
