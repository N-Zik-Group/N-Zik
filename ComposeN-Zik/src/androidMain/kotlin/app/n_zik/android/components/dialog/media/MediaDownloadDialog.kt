package app.n_zik.android.components.dialog.media

import android.content.Context
import kotlinx.coroutines.launch

import androidx.compose.runtime.MutableState
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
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

    internal fun confirmDownload(owner: ProfileDownloadCommands, requirePlayer: Boolean) {
        val allSongs = confirmationSongs
        val downloads = MyDownloadHelper.downloads.value
        val songsToDownload = allSongs.filter { song -> canStartManualDownload(downloads[song.id]?.state) }

        if (songsToDownload.isEmpty()) {
            Toaster.i(R.string.downloads_empty_message)
            onDismiss()
            return
        }

        if (requirePlayer && binder == null) {
            Toaster.e(R.string.common_error_title)
            return
        }

        val cache = binder?.cache
        onBatchStart(songsToDownload.size)
        onDismiss()
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            runAdmittedDownloadBatch(appContext(), songsToDownload, cache, owner)
        }
    }
}

/** Runs song-row download toggles with their existing cache preparation. */
@UnstableApi
internal suspend fun runDownloadBatch(
    songs: List<Song>,
    cache: Cache?,
    onAction: ( Song ) -> Unit
) {
    if (songs.isEmpty()) return
    Database.awaitWriteBatch(retries = 1) {
        songs.forEach { song ->
            prepareSongDownload(song.id, cache)
            onAction(song)
        }
    }
}

/** Prepares each track only when the download helper has admitted it. */
@UnstableApi
internal suspend fun runAdmittedDownloadBatch(
    context: Context,
    songs: List<Song>,
    cache: Cache?,
    owner: ProfileDownloadCommands,
) {
    if (songs.isEmpty()) return
    Database.awaitWriteBatch(retries = 1) {
        songs.forEach { song ->
            MyDownloadHelper.addDownloadInBatch(context, song.asMediaItem, owner) {
                prepareSongDownload(song.id, cache)
            }
        }
    }
}

@UnstableApi
internal suspend fun prepareSongDownload(songId: String, cache: Cache?) {
    cache?.removeResource(songId)
    Database.awaitWriteBatch {
        formatTable.deleteBySongId(songId)
    }
    MyDownloadHelper.songUrlCache.invalidate(songId)
}

