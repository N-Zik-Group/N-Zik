package app.n_zik.android.feature.library.playlists.screen.actions

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.design.dialog.tab.requestBatchDownloadRemoval
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.collection.collectionToolbarAction
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.progress.BatchSubmissionStopped
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.submission.canStartManualDownload
import app.n_zik.android.data.downloads.utils.submission.unavailableBatchDownloadIds
import app.n_zik.android.data.downloads.utils.progress.withDownloadBatch
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.innertube.Innertube

internal fun List<Innertube.SongItem>.removablePlaylistDownloads(requestIds: Set<String>): Sequence<Innertube.SongItem> =
    asSequence().filter { it.key in requestIds }.distinctBy { it.key }

@UnstableApi
private fun List<Innertube.SongItem>.downloadTargets(): List<Innertube.SongItem> {
    val excluded = MyDownloadHelper.downloads.value.unavailableBatchDownloadIds(MyDownloadHelper.recoveringDownloads.value)
    return filterNot { it.key in excluded }.distinctBy(Innertube.SongItem::key)
}

/** Queues a single playlist batch or removes existing requests when downloadState is true. */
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
    val eligible = songs.downloadTargets()
    if (eligible.isEmpty()) return
    val items = eligible.map(Innertube.SongItem::asMediaItem)
    if (!isNetworkConnected(context)) {
        MyDownloadHelper.copyCachedDownloadBatch(context, items, owner, requestAllowed)
        return
    }
    var submitted = 0
    MyDownloadHelper.withDownloadBatch(owner, items.size, { submitted }, requestAllowed) { batch ->
        try {
            // Each add queues its own insert. Never hold the Room writer while waiting for recovery.
            withContext(batch) {
                MyDownloadHelper.forEachReadyMediaItem(items) { item ->
                    batch.ensureAllowed()
                    if (!isNetworkConnected(context)) {
                        Toaster.noInternet()
                        throw BatchSubmissionStopped()
                    }
                    if (!canStartManualDownload(MyDownloadHelper.downloads.value[item.mediaId]?.state)) {
                        return@forEachReadyMediaItem
                    }
                    if (MyDownloadHelper.addDownloadInBatch(context, item, owner)) submitted++
                }
            }
        } catch (_: BatchSubmissionStopped) {
            return@withDownloadBatch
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
        val recovering by MyDownloadHelper.recoveringDownloads.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
        val excluded = remember(downloadsMapState, recovering) {
            downloadsMapState.unavailableBatchDownloadIds(recovering)
        }
        val currentPlayableSelection by rememberUpdatedState(playableSelection)
        return collectionToolbarAction(
            ToolbarControl.DOWNLOAD,
            enabled = !toolbarLoading && actionSongs.any {
                it.key !in dislikedSongs && it.key !in excluded
            },
            dismissMenu = false,
        ) {
            if (!ownsBrowse()) return@collectionToolbarAction
            val targets = currentPlayableSelection().downloadTargets()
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
                    val songs = capturedSongs.downloadTargets()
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
