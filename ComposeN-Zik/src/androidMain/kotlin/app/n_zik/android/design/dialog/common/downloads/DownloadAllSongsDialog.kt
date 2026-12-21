package app.n_zik.android.design.dialog.common.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.submission.unavailableBatchDownloadIds
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.library.media.dialog.MediaDownloadDialog
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal

@UnstableApi
class DownloadAllSongsDialog internal constructor(
    pendingSongs: MutableState<List<Song>?>,
    sourceSongs: () -> List<Song>,
    binder: PlayerServiceModern.Binder?,
    private val pendingOwner: MutableState<ProfileDownloadCommands?> = mutableStateOf(null),
    private val requirePlayer: Boolean = true,
    private val allowOffline: Boolean = false,
    private val unavailableIds: () -> Set<String> = {
        MyDownloadHelper.downloads.value.unavailableBatchDownloadIds(MyDownloadHelper.recoveringDownloads.value)
    },
) : MediaDownloadDialog(pendingSongs, { sourceSongs().filterNot { it.isLocal } }, binder), MenuIcon, Descriptive {

    companion object {
        @Composable
        operator fun invoke(
            getSongs: () -> List<Song>
        ): DownloadAllSongsDialog = invoke(requirePlayer = true, getSongs = getSongs)

        @Composable
        internal fun forCollection(getSongs: () -> List<Song>): DownloadAllSongsDialog =
            invoke(requirePlayer = true, allowOffline = true, getSongs = getSongs)

        @Composable
        internal operator fun invoke(
            requirePlayer: Boolean,
            allowOffline: Boolean = false,
            getSongs: () -> List<Song>,
        ): DownloadAllSongsDialog {
            val downloads = MyDownloadHelper.downloads.collectAsStateWithLifecycle()
            val recovering = MyDownloadHelper.recoveringDownloads.collectAsStateWithLifecycle()
            return DownloadAllSongsDialog(
                remember { mutableStateOf(null) }, getSongs, LocalPlayerServiceBinder.current,
                pendingOwner = remember { mutableStateOf(null) },
                requirePlayer = requirePlayer,
                allowOffline = allowOffline,
                unavailableIds = { downloads.value.unavailableBatchDownloadIds(recovering.value) },
            )
        }
    }

    override val confirmationTitle: String
        @Composable get() = stringResource(R.string.downloads_download_dialog_title)
    override val confirmationAction: String
        @Composable get() = stringResource(R.string.downloads_title)
    override val dismissOnConfirm = false

    override val messageId: Int = R.string.downloads_action_download_all
    override val menuLongClick: () -> Unit get() = ::onLongClick
    override val menuLongClickLabel: String
        @Composable get() = stringResource(messageId)
    override val iconId: Int = ToolbarAction.DOWNLOAD.icon
    internal fun excludedIds() = unavailableIds()

    override val isEnabled: Boolean get() {
        val excluded = unavailableIds()
        return getSongs().any { it.id !in excluded }
    }
    override val dialogTitle: String
        @Composable
        get() {
            val count = confirmationSongs.size
            return if( count > 0 )
                stringResource( R.string.downloads_download_all_count_confirmation, count )
            else
                stringResource( R.string.downloads_download_all_confirmation )
        }
    override val menuIconTitle: String
        @Composable
        get() = stringResource( R.string.downloads_title )

    override fun onShortClick() {
        if (isActive) return
        val excluded = unavailableIds()
        val songs = getSongs().filterNot { it.id in excluded }.distinctBy(Song::id)
        if (songs.isNotEmpty()) {
            openForSongs(songs)
        } else {
            Toaster.toast(
                appTextResources().getString(R.string.downloads_empty_message),
                type = Toaster.Type.INFO
            )
        }
    }

    override fun openForSongs(songs: List<Song>) {
        val owner = ProfileDownloadCommands.capture(appContext()) ?: return Toaster.e(R.string.common_error_title)
        pendingOwner.value = owner
        super.openForSongs(songs)
    }

    override fun onDismiss() {
        pendingOwner.value = null
        super.onDismiss()
    }

    override fun onBatchStart( count: Int ) {
        MyDownloadHelper.startBatchDownload( count )
    }

    override fun onConfirm() {
        if (!isActive) return
        val context = appContext()
        val owner = pendingOwner.value
        if (owner == null || owner != ProfileDownloadCommands.capture(context)) {
            onDismiss()
            Toaster.e(R.string.common_error_title)
            return
        }
        val online = isNetworkConnected(context)
        if (!online && !allowOffline) {
            Toaster.noInternet()
            return
        }
        confirmDownload(owner, requirePlayer, online)
    }
}
