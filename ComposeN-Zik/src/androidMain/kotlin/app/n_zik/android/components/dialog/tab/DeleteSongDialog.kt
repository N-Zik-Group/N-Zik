package app.n_zik.android.components.dialog.tab

import android.content.ContentUris
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.components.themed.DeleteDialog
import app.n_zik.android.core.utils.Toaster
import timber.log.Timber
import java.io.File
import java.io.IOException
import app.n_zik.android.extensions.audiobar.utils.WaveformExtractor
import app.n_zik.android.appContext
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
open class DeleteSongDialog(
    activeState: MutableState<Boolean>,
    menuState: MenuState,
    private val binder: PlayerServiceModern.Binder?,
    private val getSong: () -> Song?,
    confirmedSongState: MutableState<Song?> = mutableStateOf(null),
) : DeleteDialog(activeState, menuState) {

    companion object {
        @Composable
        operator fun invoke(getSong: () -> Song?): DeleteSongDialog {
            val menuState = LocalMenuState.current
            val binder = LocalPlayerServiceBinder.current
            val activeState = remember { mutableStateOf(false) }
            val confirmedSong = remember { mutableStateOf<Song?>(null) }
            val currentSong = rememberUpdatedState(getSong)
            return remember(menuState, binder) {
                DeleteSongDialog(activeState, menuState, binder, { currentSong.value() }, confirmedSong)
            }
        }
    }

    override var isActive: Boolean by activeState
    private var confirmedSong by confirmedSongState

    override fun onShortClick() {
        if (isActive) return
        confirmedSong = getSong() ?: return
        super.onShortClick()
    }

    override val confirmationTitle: String
        @Composable get() = stringResource(R.string.song_delete_dialog_title)
    override val confirmationAction: String
        @Composable get() = stringResource(R.string.common_action_delete)

    override val dialogTitle: String
        @Composable
        get() {
            val target = confirmedSong?.cleanTitle()?.takeIf(String::isNotBlank) ?: confirmedSong?.id
            val question = stringResource(R.string.song_delete_confirmation)
            return when {
                target == null -> question
                confirmedSong?.isLocal == true -> stringResource(R.string.song_delete_local_target_confirmation, target)
                else -> stringResource(R.string.song_delete_target_confirmation, target, question)
            }
        }

    override fun onConfirm() {
        confirmedSong?.takeIf { isActive }?.let { s ->
            val context = appContext()
            val owner = ProfileWorkOwner.capture(context)
            menuState.hide()
            NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
                try {
                    Database.awaitWriteBatch(retries = 1) {
                        if (s.isLocal) {
                            check(owner != null && ProfileWorkOwner.isBound(context, owner))
                        }
                        deleteSongFiles(s)
                        evictSongCache { binder?.cache?.removeResource(s.id) }
                        evictSongCache { binder?.downloadCache?.removeResource(s.id) }
                        awaitWriteBatch {
                            transaction {
                                songPlaylistMapTable.deleteBySongId(s.id)
                                formatTable.deleteBySongId(s.id)
                                songTable.delete(s)
                            }
                        }
                        WaveformExtractor.deleteWaveform(context, s.id)
                    }
                    if (owner != null && ProfileWorkOwner.isBound(context, owner)) {
                        MyDownloadHelper.removeDownload(context, s.asMediaItem)
                    }
                    Toaster.i(R.string.common_delete_success)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.tag("DeleteSongDialog").w("Unable to delete song (%s)", error.javaClass.simpleName)
                    Toaster.e(
                        when {
                            s.isLocal && error is SecurityException -> R.string.song_delete_local_permission_required
                            s.isLocal && error is LocalSongDeletionException -> R.string.song_delete_local_file_failed
                            else -> R.string.common_error_title
                        }
                    )
                }
            }
        }

        onDismiss()
    }
}

internal fun evictSongCache(evict: () -> Unit) {
    try {
        evict()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("DeleteSongDialog").w("Unable to evict cached audio (%s)", error.javaClass.simpleName)
    }
}

internal class LocalSongDeletionException : IOException("Local audio file deletion could not be verified")

internal fun deleteLocalSongFile(song: Song) {
    val mediaStoreId = song.id.removePrefix(LOCAL_KEY_PREFIX).toLongOrNull()
        ?.takeIf { song.id.startsWith(LOCAL_KEY_PREFIX) && it > 0 }
        ?: throw LocalSongDeletionException()
    val resolver = appContext().contentResolver
    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaStoreId)
    val path = resolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
    val audioFile = path?.takeIf(String::isNotBlank)?.let(::File)?.takeIf(File::isAbsolute)?.canonicalFile
        ?: throw LocalSongDeletionException()
    confirmLocalSongDeletion(
        deleteMediaRow = { resolver.delete(uri, null, null) },
        isFileAbsent = {
            try {
                Os.lstat(audioFile.path)
                false
            } catch (error: ErrnoException) {
                error.errno == OsConstants.ENOENT
            }
        },
    )
}

internal fun confirmLocalSongDeletion(deleteMediaRow: () -> Int, isFileAbsent: () -> Boolean) {
    // MediaStore can remove the row even if its physical file deletion fails.
    if (deleteMediaRow() != 1 || !isFileAbsent()) throw LocalSongDeletionException()
}

/**
 * Deletes the backing file of a local [song] on [NzikDispatchers.DATA]; no-op for non-local songs.
 * [delete] is injectable so the dispatch can be verified without MediaStore.
 */
internal suspend fun deleteSongFiles(song: Song, delete: (Song) -> Unit = ::deleteLocalSongFile) {
    if (song.isLocal) {
        withContext( NzikDispatchers.DATA ) { delete( song ) }
    }
}
