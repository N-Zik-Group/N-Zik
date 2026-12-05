package app.n_zik.android.components.dialog.media

import android.content.Context
import kotlinx.coroutines.launch

import androidx.compose.runtime.MutableState
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.appContext
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.download.utils.canStartManualDownload
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.ui.components.tab.toolbar.ConfirmDialog
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.coroutines.NzikDispatchers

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
        val songsToDownload = allSongs.filter { song -> canStartManualDownload(downloads[song.id]?.state) }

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

        if (online) onBatchStart(songsToDownload.size)
        onDismiss()
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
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
    Database.awaitWriteBatch(retries = 1) {
        songs.forEach { song ->
            MyDownloadHelper.addDownloadInBatch(context, song.asMediaItem, owner)
        }
    }
}
