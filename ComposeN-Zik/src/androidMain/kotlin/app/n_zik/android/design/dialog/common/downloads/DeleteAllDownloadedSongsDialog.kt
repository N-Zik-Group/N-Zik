package app.n_zik.android.design.dialog.common.downloads

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.library.media.dialog.MediaDownloadDialog
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern

@UnstableApi
class DeleteAllDownloadedSongsDialog(
    pendingSongs: MutableState<List<Song>?>,
    getSongs: () -> List<Song>,
    binder: PlayerServiceModern.Binder?,
    private val removableSongIds: () -> Set<String> = ::downloadRequestIds,
) : MediaDownloadDialog(pendingSongs, getSongs, binder), MenuIcon, Descriptive {

    companion object {
        @Composable
        operator fun invoke(getSongs: () -> List<Song>): DeleteAllDownloadedSongsDialog {
            val downloads = MyDownloadHelper.downloads.collectAsStateWithLifecycle()
            return invoke(getSongs, removableSongIds = { downloads.value.keys })
        }

        @Composable
        operator fun invoke(
            getSongs: () -> List<Song>,
            removableSongIds: () -> Set<String>,
        ) =
            DeleteAllDownloadedSongsDialog(
                remember { mutableStateOf(null) },
                getSongs,
                LocalPlayerServiceBinder.current,
                removableSongIds,
            )
    }

    override val confirmationTitle: String
        @Composable get() = stringResource(R.string.downloads_delete_dialog_title)
    override val confirmationAction: String
        @Composable get() = stringResource(R.string.common_action_delete)

    override val messageId: Int = R.string.downloads_action_remove_all
    override val iconId: Int = ToolbarAction.DELETE_DOWNLOADS.icon
    override val isEnabled: Boolean get() {
        val requests = removableSongIds()
        return requests.isNotEmpty() && getSongs().any { it.id in requests }
    }
    override val dialogTitle: String
        @Composable
        get() {
            val count = confirmationSongs.size
            return if( count > 0 )
                stringResource( R.string.downloads_delete_all_count_confirmation, count )
            else
                stringResource( R.string.downloads_delete_all_confirmation )
        }
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override fun onShortClick() {
        val requestIds = removableSongIds()
        val songs = getSongs().filter { it.id in requestIds }.distinctBy(Song::id)
        if (songs.isNotEmpty()) {
            openForSongs(songs)
        } else {
            Toaster.toast(
                appTextResources().getString(R.string.downloads_nothing_to_delete),
                type = Toaster.Type.INFO
            )
        }
    }

    override fun onConfirm() {
        val requestIds = removableSongIds()
        val downloadedSongs = confirmationSongs.filter { it.id in requestIds }

        if (downloadedSongs.isEmpty()) {
            Toaster.i(R.string.downloads_nothing_to_delete)
            onDismiss()
            return
        }

        onDismiss()
        val context = appContext()
        val owner = ProfileDownloadCommands.capture(context) ?: return Toaster.e(R.string.common_error_title)
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            requestBatchDownloadRemoval(context, downloadedSongs.map(Song::asMediaItem), owner,
                hasRequest = { it in removableSongIds() })
        }
    }
}

@UnstableApi
private fun downloadRequestIds(): Set<String> = MyDownloadHelper.downloads.value.keys

/** Reports the commands accepted by Android while the download service removes the files. */
@UnstableApi
internal suspend fun requestBatchDownloadRemoval(
    context: Context,
    items: List<MediaItem>,
    owner: ProfileDownloadCommands,
    hasRequest: (String) -> Boolean = { it in MyDownloadHelper.downloads.value },
    requestAllowed: () -> Boolean = { true },
) {
    var accepted = 0
    var failed = 0
    for (item in items.distinctBy { it.mediaId }) {
        if (!requestAllowed()) return
        if (!hasRequest(item.mediaId)) continue
        try {
            MyDownloadHelper.requestDownloadRemoval(context, item, owner)
            accepted++
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("DownloadRemoval").e(error, "Unable to request download removal")
            failed++
        }
    }
    if (!requestAllowed()) return
    when {
        accepted == 0 && failed == 0 -> Toaster.i(R.string.downloads_nothing_to_delete)
        accepted == 0 -> Toaster.e(R.string.downloads_removal_request_failed)
        failed > 0 -> Toaster.w(R.string.downloads_removal_requests_partial, accepted, accepted + failed)
        else -> Toaster.s(R.string.library_cleanup_download_removal_requested)
    }
}
