package app.n_zik.android.data.downloads.utils

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalDownloadHelper
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.data.downloads.utils.startup.restoreDownloadsOnForeground
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.hasAvailableStreamingEntry
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.manager.removeDownload

const val DOWNLOAD_INDICATOR_SIZE_NORMAL = 18
const val DOWNLOAD_INDICATOR_SIZE_SWIPE = 20
const val DOWNLOAD_INDICATOR_STROKE_WIDTH = 2
internal const val DOWNLOAD_STATE_ABSENT = -1

@UnstableApi
@Composable
fun InitDownloader() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(context, lifecycle) {
        withContext(NzikDispatchers.DATA) {
            initDownloadManagerOffMain(context.applicationContext)
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            MyDownloadHelper.restoreDownloadsOnForeground(context.applicationContext)
        }
    }
}


@UnstableApi
@Composable
fun downloadedStateMedia(mediaId: String): DownloadedStateMedia {
    if (LocalThemePreview.current != null) return DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
    val binder = LocalPlayerServiceBinder.current

    val isDownloaded by remember(mediaId) {
        MyDownloadHelper.visibleDownloads.map { downloads ->
            downloads[mediaId]?.state == Download.STATE_COMPLETED
        }
    }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)
    val isCached = isStreamingCached(binder, mediaId)

    return when {
        isDownloaded && isCached -> DownloadedStateMedia.CACHED_AND_DOWNLOADED
        isDownloaded && !isCached -> DownloadedStateMedia.DOWNLOADED
        !isDownloaded && isCached -> DownloadedStateMedia.CACHED
        else -> DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
    }
}

@Composable
@UnstableApi
internal fun isStreamingCached(binder: PlayerServiceModern.Binder?, songId: String): Boolean =
    key(binder, songId) {
        val cached by remember {
            binder?.streamingCacheTotals?.map { snapshot ->
                if (snapshot == null) false
                else {
                    val cache = binder.cache
                    binder.streamingCacheTotals.value != null && cache.hasAvailableStreamingEntry(songId)
                }
            } ?: flowOf(false)
        }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)
        cached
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
        MyDownloadHelper.visibleDownloads.map { downloads -> downloads[songId]?.state == Download.STATE_COMPLETED }
    }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)
    val isCached = isStreamingCached(binder, songId)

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
) {
    if (mediaItem.isLocal) return
    if (downloadState) {
        MyDownloadHelper.removeDownload(context, mediaItem)
    } else {
        MyDownloadHelper.addDownload(context, mediaItem)
    }
}

/** Enqueues audio in the download cache while keeping the existing playback cache available. */
@UnstableApi
internal fun startPlaylistRowDownload(context: Context, mediaItem: MediaItem) {
    MyDownloadHelper.addDownload(context, mediaItem)
}

@UnstableApi
@Composable
fun getDownloadState(mediaId: String): Int {
    if (LocalThemePreview.current != null) return DOWNLOAD_STATE_ABSENT
    val downloader = LocalDownloadHelper.current
    return key(downloader, mediaId) {
        val downloadFlow = remember(downloader, mediaId) { downloader.visibleDownloads.map { it[mediaId] } }
        val download by downloadFlow.collectAsStateWithLifecycle(
            initialValue = downloader.visibleDownloads.value[mediaId],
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
