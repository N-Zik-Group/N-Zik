package app.n_zik.android.feature.podcast.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.core.media.asPodcastMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube

@Composable
internal fun rememberPodcastEpisodeDownloadStates(
    browseId: String,
    episodes: List<Innertube.Podcast.EpisodeItem>,
): State<Map<String, DownloadedStateMedia>> {
    val downloadsMapState by MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(
        initialValue = MyDownloadHelper.visibleDownloads.value,
        context = NzikDispatchers.DATA,
    )
    val downloadedIds by remember {
        derivedStateOf {
            downloadsMapState.values
                .filter { it.state == Download.STATE_COMPLETED }
                .mapTo(HashSet()) { it.request.id }
        }
    }
    return remember(browseId, episodes) {
        derivedStateOf {
            episodes.associate { episode ->
                val songId = episode.asPodcastMediaItem(browseId).mediaId
                songId to when {
                    songId in downloadedIds -> DownloadedStateMedia.DOWNLOADED
                    else -> DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
                }
            }
        }
    }
}
