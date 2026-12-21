package app.n_zik.android.feature.home.screen.library

import java.io.IOException
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.canRefreshPlaylist
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.feature.library.playlists.actions.refreshPlaylistSource

internal data class HomeLibraryRefreshResult(val refreshedPodcasts: Int, val failedPodcasts: Int)

/** The screen reports transport failures that the background sync queue would retry. */
internal suspend fun runHomeLibrarySync(
    onNetworkFailure: (IOException) -> Unit = { error ->
        Timber.tag("HomeLibrary").w(error, "Could not sync the YouTube library")
        Toaster.e(R.string.sync_failed)
    },
    sync: suspend () -> Boolean,
): Boolean = try {
    sync()
} catch (error: IOException) {
    onNetworkFailure(error)
    false
}

/** Refresh the visible podcast snapshots. */
internal suspend fun refreshHomeLibraryPodcasts(
    targets: List<PlaylistPreview>,
    refreshPodcast: suspend (Playlist) -> Boolean = { refreshPlaylistSource(it) },
): HomeLibraryRefreshResult {
    val supported = targets.map { it.playlist }.distinctBy { it.id }.filter(::canRefreshPlaylist)
    var refreshed = 0
    var failed = 0
    supported.filter { playlistLinkKind(it.browseId) == PlaylistLinkKind.YouTubePodcast }.forEach { podcast ->
        try {
            if (refreshPodcast(podcast)) refreshed++ else failed++
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("HomeLibraryRefresh").e(error, "Unable to refresh podcast snapshot")
            failed++
        }
    }
    return HomeLibraryRefreshResult(refreshed, failed)
}
