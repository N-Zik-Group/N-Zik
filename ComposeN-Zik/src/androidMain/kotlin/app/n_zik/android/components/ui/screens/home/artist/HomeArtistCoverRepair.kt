package app.n_zik.android.components.ui.screens.home.artist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.n_zik.innertube.YtMusic
import app.n_zik.android.core.database.Database
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.models.Artist
import app.n_zik.android.core.ondevice.isDeviceArtistId
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import app.n_zik.android.core.metadata.MODIFIED_PREFIX
import timber.log.Timber
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun HomeArtistCoverRepair(
    artist: Artist,
    allowRepair: Boolean,
    offlineMode: Boolean,
    attemptedCovers: MutableSet<String>,
    coverConcurrency: Semaphore,
    coroutineScope: CoroutineScope,
) {
    if (allowRepair && artist.thumbnailUrl == null && !isDeviceArtistId(artist.id) && !offlineMode) LaunchedEffect(artist.id) {
        val id = artist.id
        if (attemptedCovers.add(id)) coroutineScope.launch(NzikDispatchers.DATA) {
            coverConcurrency.withPermit {
                YtMusic.getArtistPage(id.removePrefix(MODIFIED_PREFIX))
                    .onSuccess { page ->
                        page?.artist?.thumbnail?.url?.let { url ->
                            Database.asyncTransaction { artistTable.fillMissingCover(id, url) }
                        }
                    }
                    .onFailure { error ->
                        if (error is CancellationException) throw error
                        Timber.tag("HomeArtist").w(error, "Could not repair artist cover")
                    }
            }
        }
    }
}
