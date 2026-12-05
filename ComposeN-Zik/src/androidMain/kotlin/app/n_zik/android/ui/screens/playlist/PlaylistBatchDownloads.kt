package app.n_zik.android.ui.screens.playlist

import android.content.Context
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.components.dialog.tab.requestBatchDownloadRemoval
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.canStartManualDownload
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.innertube.Innertube

internal fun List<Innertube.SongItem>.removablePlaylistDownloads(requestIds: Set<String>): Sequence<Innertube.SongItem> =
    asSequence().filter { it.key in requestIds }.distinctBy { it.key }

/**
 * Runs the download batch on the caller's dispatcher so all songs share one scope.
 *
 * @param downloadState `false` queues downloads and `true` removes them.
 */
@UnstableApi
internal suspend fun processPlaylistBatch(
    songs: List<Innertube.SongItem>?,
    context: Context,
    downloadState: Boolean,
    requestAllowed: () -> Boolean = { true },
) {
    if (songs.isNullOrEmpty()) return

    if (!requestAllowed()) return
    val owner = ProfileDownloadCommands.capture(context) ?: return Toaster.e(
        if (downloadState) R.string.downloads_removal_request_failed else R.string.common_error_title,
    )
    if (downloadState) {
        requestBatchDownloadRemoval(context, songs.map(Innertube.SongItem::asMediaItem), owner, requestAllowed = requestAllowed)
        return
    }
    val downloads = MyDownloadHelper.downloads.value
    val eligible = songs.filter { canStartManualDownload(downloads[it.key]?.state) }.distinctBy(Innertube.SongItem::key)
    if (eligible.isEmpty()) return
    if (!isNetworkConnected(context)) {
        MyDownloadHelper.copyCachedDownloadBatch(context, eligible.map(Innertube.SongItem::asMediaItem), owner, requestAllowed)
        return
    }
    val submitted = mutableSetOf<String>()
    MyDownloadHelper.startBatchDownload(eligible.size)
    try {
        Database.awaitWriteBatch(retries = 1) {
            for (songItem in eligible) {
                if (!requestAllowed()) break
                if (!isNetworkConnected(context)) {
                    Toaster.noInternet()
                    break
                }
                val mediaItem = songItem.asMediaItem
                val scheduled = MyDownloadHelper.addDownloadInBatch(context, mediaItem, owner)
                if (scheduled) submitted += songItem.key
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("PlaylistSongList").e(error, "Unable to submit playlist downloads")
        Toaster.e(R.string.downloads_failed)
    } finally {
        if (submitted.isEmpty()) MyDownloadHelper.resetBatch()
        else MyDownloadHelper.skipBatchCompleted(eligible.size - submitted.size)
    }
}
