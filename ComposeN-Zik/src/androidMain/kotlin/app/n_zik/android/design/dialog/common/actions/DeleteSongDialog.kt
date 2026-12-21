package app.n_zik.android.design.dialog.common.actions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.ondevice.LocalSongDeletionException
import app.n_zik.android.data.ondevice.deleteSongFiles
import app.n_zik.android.data.ondevice.evictSongCache
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.integration.audiobar.waveform.WaveformExtractor
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal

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
