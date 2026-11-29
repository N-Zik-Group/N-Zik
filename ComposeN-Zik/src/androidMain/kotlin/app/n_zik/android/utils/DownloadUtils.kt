package app.n_zik.android.utils
import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import app.n_zik.android.LocalDownloadHelper



import app.n_zik.android.core.network.utils.isNetworkAvailable
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.core.database.Database
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.initDownloadManagerOffMain
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import android.content.Context

const val DOWNLOAD_INDICATOR_SIZE_NORMAL = 18
const val DOWNLOAD_INDICATOR_SIZE_SWIPE = 20
const val DOWNLOAD_INDICATOR_STROKE_WIDTH = 2
internal const val DOWNLOAD_STATE_ABSENT = -1

@UnstableApi
@Composable
fun InitDownloader() {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        withContext(NzikDispatchers.DATA) {
            initDownloadManagerOffMain(context)
        }
    }
}


@UnstableApi
@Composable
fun downloadedStateMedia(mediaId: String): DownloadedStateMedia {
    if (LocalThemePreview.current != null) return DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
    val binder = LocalPlayerServiceBinder.current

    val cachedBytes = remember(mediaId) {
        binder?.cache?.getCachedBytes(mediaId, 0, -1)
    }

    val isDownloaded by remember(mediaId) {
        MyDownloadHelper.getDownload(mediaId).map { download ->
            download?.state == Download.STATE_COMPLETED
        }
    }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)
    val isCached by remember {
        Database.formatTable.findBySongId( mediaId ).map {
            it?.contentLength == cachedBytes
        }
    }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)

    return when {
        isDownloaded && isCached -> DownloadedStateMedia.CACHED_AND_DOWNLOADED
        isDownloaded && !isCached -> DownloadedStateMedia.DOWNLOADED
        !isDownloaded && isCached -> DownloadedStateMedia.CACHED
        else -> DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
    }
}

@UnstableApi
@Composable
fun getDownloadStateMedia(
    binder: PlayerServiceModern.Binder,
    songId: String
): DownloadedStateMedia {
    if( songId.startsWith( LOCAL_KEY_PREFIX, true ) )
        return DownloadedStateMedia.DOWNLOADED

    val isDownloaded by remember(songId) {
        MyDownloadHelper.getDownload(songId)
            .map { download -> download?.state == Download.STATE_COMPLETED }
    }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)
    val isCached by remember(binder, songId) {
        Database.formatTable
            .findBySongId( songId )
            .map {
                if( it?.contentLength == null )
                    return@map false
                binder.cache.isCached( it.songId, 0, it.contentLength )
            }
    }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)

    return when {
        isDownloaded && isCached  -> DownloadedStateMedia.CACHED_AND_DOWNLOADED
        isDownloaded && !isCached -> DownloadedStateMedia.DOWNLOADED
        !isDownloaded && isCached -> DownloadedStateMedia.CACHED
        // !isDownloaded && !isCached
        else                      -> DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
    }
}

@UnstableApi
fun manageDownload(
    context: Context,
    mediaItem: MediaItem,
    downloadState: Boolean = false
) = manageDownload(context, mediaItem, downloadState, beforeEnqueue = null)

@UnstableApi
internal fun manageDownload(
    context: Context,
    mediaItem: MediaItem,
    downloadState: Boolean,
    beforeEnqueue: (() -> Unit)?,
) {

    if (mediaItem.isLocal) return

    if (downloadState) {
        MyDownloadHelper.removeDownload(context = context, mediaItem = mediaItem)
    }
    else {
        if (context.isNetworkAvailable) {
            if (beforeEnqueue == null) MyDownloadHelper.addDownload(context, mediaItem)
            else MyDownloadHelper.addDownload(context, mediaItem, beforeEnqueue)
        }
    }

}


/** Prepares a swiped playlist row only after the download passes queue eligibility. */
@UnstableApi
internal fun startPlaylistRowDownload(context: Context, mediaItem: MediaItem, cache: Cache?) {
    MyDownloadHelper.addDownload(context, mediaItem) {
        cache?.removeResource(mediaItem.mediaId)
        Database.asyncTransaction {
            formatTable.updateContentLengthOf(mediaItem.mediaId)
        }
    }
}

@UnstableApi
@Composable
fun getDownloadState(mediaId: String): Int {
    if (LocalThemePreview.current != null) return DOWNLOAD_STATE_ABSENT
    val downloader = LocalDownloadHelper.current
    return key(downloader, mediaId) {
        val downloadFlow = remember { downloader.getDownload(mediaId) }
        val download by downloadFlow.collectAsStateWithLifecycle(
            initialValue = downloader.downloads.value[mediaId],
            context = NzikDispatchers.DATA,
        )
        download?.state ?: DOWNLOAD_STATE_ABSENT
    }
}

@UnstableApi
@Composable
fun getDownloadProgress(mediaId: String): Float {
    if (LocalThemePreview.current != null) return 0f
    val downloader = LocalDownloadHelper.current
    return downloader.progresses.collectAsStateWithLifecycle().value[mediaId] ?: 0f
}

@OptIn(UnstableApi::class)
@Composable
fun isDownloadedSong(mediaId: String): Boolean {
    return when (downloadedStateMedia(mediaId)) {
        DownloadedStateMedia.CACHED -> false
        DownloadedStateMedia.CACHED_AND_DOWNLOADED, DownloadedStateMedia.DOWNLOADED -> true
        else -> false
    }
}


