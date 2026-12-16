package app.n_zik.android.ui.screens.playlist

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.AboveMenuDialogPresence
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.components.dialog.tab.requestBatchDownloadRemoval
import app.n_zik.android.components.settings.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.components.ui.collectionToolbarAction
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.canStartManualDownload
import app.n_zik.android.download.utils.withDownloadBatch
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.coroutines.NzikDispatchers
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
    MyDownloadHelper.withDownloadBatch(owner, eligible.size, { submitted.size }) { batch ->
        try {
            Database.awaitWriteBatch(retries = 1) {
                // Room schedules writes independently of the caller. Reattach cancellation and batch identity.
                withContext(batch.job + batch) {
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
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("PlaylistSongList").e(error, "Unable to submit playlist downloads")
            Toaster.e(R.string.downloads_failed)
        }
    }
}

@Composable
internal fun rememberPlaylistBatchDownloads(browseId: String): PlaylistBatchDownloads {
    val pendingDownloadSongs = remember(browseId) { mutableStateOf<List<Innertube.SongItem>?>(null) }
    val pendingDeleteDownloads = remember(browseId) { mutableStateOf<PlaylistDownloadRemoval?>(null) }
    return remember(pendingDownloadSongs, pendingDeleteDownloads) {
        PlaylistBatchDownloads(pendingDownloadSongs, pendingDeleteDownloads)
    }
}

internal class PlaylistDownloadRemoval(val songs: List<Innertube.SongItem>)

internal class PlaylistBatchDownloads(
    pendingDownloadSongs: MutableState<List<Innertube.SongItem>?>,
    pendingDeleteDownloads: MutableState<PlaylistDownloadRemoval?>,
) {
    private var pendingDownloadSongs by pendingDownloadSongs
    private var pendingDeleteDownloads by pendingDeleteDownloads

    @UnstableApi
    @Composable
    fun downloadAction(
        toolbarLoading: Boolean,
        actionSongs: List<Innertube.SongItem>,
        dislikedSongs: List<String>,
        downloadsMapState: Map<String, Download>,
        playableSelection: () -> List<Innertube.SongItem>,
        ownsBrowse: () -> Boolean,
    ): MenuIcon {
        val currentPlayableSelection by rememberUpdatedState(playableSelection)
        return collectionToolbarAction(
            ToolbarControl.DOWNLOAD,
            enabled = !toolbarLoading && actionSongs.any {
                it.key !in dislikedSongs && canStartManualDownload(downloadsMapState[it.key]?.state)
            },
            dismissMenu = false,
        ) {
            if (!ownsBrowse()) return@collectionToolbarAction
            val requests = MyDownloadHelper.downloads.value
            val targets = currentPlayableSelection().filter { canStartManualDownload(requests[it.key]?.state) }
            if (targets.isEmpty()) Toaster.i(R.string.downloads_empty_message) else pendingDownloadSongs = targets
        }
    }

    @UnstableApi
    @Composable
    fun deleteAction(
        toolbarLoading: Boolean,
        actionSongs: List<Innertube.SongItem>,
        downloadsMapState: Map<String, Download>,
        selectedSongs: () -> List<Innertube.SongItem>,
        ownsBrowse: () -> Boolean,
    ): MenuIcon {
        val currentSelectedSongs by rememberUpdatedState(selectedSongs)
        return collectionToolbarAction(
            ToolbarControl.DELETE_DOWNLOADS,
            enabled = !toolbarLoading && actionSongs.removablePlaylistDownloads(downloadsMapState.keys).any(),
            dismissMenu = false,
        ) {
            if (!ownsBrowse()) return@collectionToolbarAction
            val downloadRequests = MyDownloadHelper.downloads.value
            val targets = currentSelectedSongs().removablePlaylistDownloads(downloadRequests.keys).toList()
            if (targets.isEmpty()) Toaster.i(R.string.downloads_nothing_to_delete)
            else pendingDeleteDownloads = PlaylistDownloadRemoval(targets)
        }
    }

    @UnstableApi
    @Composable
    fun Confirmations(menuState: MenuState, context: Context, ownsBrowse: () -> Boolean) {
        AboveMenuDialogPresence(menuState, target = pendingDownloadSongs) { capturedSongs ->
            ConfirmationDialog(
                title = stringResource(R.string.downloads_action_download_all),
                confirmText = stringResource(R.string.downloads_title),
                text = stringResource(R.string.downloads_download_all_count_confirmation, capturedSongs.size),
                onDismiss = { pendingDownloadSongs = null },
                dismissOnConfirm = false,
                onConfirm = {
                    if (!ownsBrowse() || pendingDownloadSongs !== capturedSongs) return@ConfirmationDialog
                    val requests = MyDownloadHelper.downloads.value
                    val songs = capturedSongs.filter { canStartManualDownload(requests[it.key]?.state) }
                    pendingDownloadSongs = null
                    if (songs.isEmpty()) {
                        Toaster.i(R.string.downloads_empty_message)
                        return@ConfirmationDialog
                    }
                    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                        processPlaylistBatch(
                            songs = songs,
                            context = context,
                            downloadState = false,
                            requestAllowed = ownsBrowse,
                        )
                    }
                }
            )
        }

        AboveMenuDialogPresence(menuState, target = pendingDeleteDownloads) { request ->
            ConfirmationDialog(
                title = stringResource(R.string.downloads_delete_dialog_title),
                confirmText = stringResource(R.string.common_action_delete),
                text = stringResource(
                    R.string.downloads_delete_all_count_confirmation,
                    request.songs.size,
                ),
                onDismiss = {
                    if (pendingDeleteDownloads === request) pendingDeleteDownloads = null
                },
                dismissOnConfirm = false,
                onConfirm = {
                    if (!ownsBrowse() || pendingDeleteDownloads !== request) return@ConfirmationDialog
                    val requests = MyDownloadHelper.downloads.value
                    val targets = request.songs.removablePlaylistDownloads(requests.keys).toList()
                    pendingDeleteDownloads = null
                    if (targets.isEmpty()) return@ConfirmationDialog
                    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                        processPlaylistBatch(
                            songs = targets,
                            context = context,
                            downloadState = true,
                            requestAllowed = ownsBrowse,
                        )
                    }
                }
            )
        }
    }
}
