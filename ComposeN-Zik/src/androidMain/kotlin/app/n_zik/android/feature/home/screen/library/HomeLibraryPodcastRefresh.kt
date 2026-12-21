package app.n_zik.android.feature.home.screen.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.models.library.PlaylistPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber

@Composable
internal fun rememberHomeLibraryPodcastRefresh(
    refreshPlaylists: suspend (List<PlaylistPreview>) -> HomeLibraryRefreshResult = { refreshHomeLibraryPodcasts(it) },
    actionTargets: () -> List<PlaylistPreview>,
): Pair<Boolean, () -> Unit> {
    val coroutineScope = rememberCoroutineScope()
    val currentActionTargets by rememberUpdatedState(actionTargets)
    val currentRefresh by rememberUpdatedState(refreshPlaylists)
    var refreshing by remember { mutableStateOf(false) }

    fun refreshPodcasts() {
        if (refreshing) {
            Toaster.e(appTextResources().getString(R.string.library_sync_already_running_message))
            return
        }
        val targetPlaylists = currentActionTargets()
        if (targetPlaylists.isEmpty()) return
        refreshing = true
        coroutineScope.launch {
            try {
                val result = currentRefresh(targetPlaylists)
                if (result.failedPodcasts > 0) Toaster.e(R.string.common_error_title)
                else if (result.refreshedPodcasts > 0) Toaster.done()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("HomeLibrary").e(error, "Failed to refresh library playlists")
                Toaster.e(R.string.common_error_title)
            } finally {
                refreshing = false
            }
        }
    }
    return refreshing to ::refreshPodcasts
}
