package app.n_zik.android.feature.library.media.dialog

import android.content.Context

import androidx.compose.runtime.MutableState
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.submission.unavailableBatchDownloadIds
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.app.navigation.tabs.toolbar.ConfirmDialog
import app.n_zik.android.core.media.asMediaItem

@UnstableApi
abstract class MediaDownloadDialog(
    private val pendingSongs: MutableState<List<Song>?>,
    protected val getSongs: () -> List<Song>,
    private val binder: PlayerServiceModern.Binder?,
): ConfirmDialog {

    override var isActive: Boolean
        get() = pendingSongs.value != null
        set(value) {
            if (value) {
                if (!isActive) openForSongs(getSongs())
            } else {
                pendingSongs.value = null
            }
        }

    protected val confirmationSongs: List<Song>
        get() = pendingSongs.value.orEmpty()

    protected open fun openForSongs(songs: List<Song>) {
        pendingSongs.value = songs.toList()
    }

    open fun onBatchStart( count: Int ) {}

    internal fun confirmDownload(owner: ProfileDownloadCommands, requirePlayer: Boolean, online: Boolean) {
        val allSongs = confirmationSongs
        val downloads = MyDownloadHelper.downloads.value
        val excluded = downloads.unavailableBatchDownloadIds(MyDownloadHelper.recoveringDownloads.value)
        val songsToDownload = allSongs.filterNot { it.id in excluded }

        if (songsToDownload.isEmpty()) {
            Toaster.i(R.string.downloads_empty_message)
            onDismiss()
            return
        }

        val context = appContext()
        if (online && requirePlayer && binder == null) {
            Toaster.e(R.string.common_error_title)
            return
        }

        onDismiss()
        val start = if (online) ({ onBatchStart(songsToDownload.size) }) else null
        MyDownloadHelper.launchMediaBatch(owner, start) {
            runAdmittedDownloadBatch(context, songsToDownload, owner, online)
        }
    }
}

/** Queues tracks after the download helper checks each request. */
@UnstableApi
internal suspend fun runAdmittedDownloadBatch(
    context: Context,
    songs: List<Song>,
    owner: ProfileDownloadCommands,
    online: Boolean,
) {
    if (songs.isEmpty()) return
    if (!online) {
        MyDownloadHelper.copyCachedDownloadBatch(context, songs.map(Song::asMediaItem), owner)
        return
    }
    var accepted = 0
    try {
        MyDownloadHelper.forEachReadySong(songs) { song ->
            if (MyDownloadHelper.addDownloadInBatch(context, song.asMediaItem, owner)) accepted++
        }
    } finally {
        MyDownloadHelper.finishMediaBatch(accepted)
    }
}
