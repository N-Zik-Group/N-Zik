package app.n_zik.android.feature.library.playlists.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.sync.playlistYouTubeAccount
import app.n_zik.android.data.sync.verifiedPlaylistMirrorAccountKey
import app.n_zik.android.data.sync.youtubePlaylistMirrorLock
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.playlists.actions.playlistPushAllowed
import app.n_zik.android.models.Playlist
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.session.YouTubeSession

@Composable
internal fun DeletePlaylistConfirmation(playlist: Playlist, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    ConfirmationDialog(
        title = stringResource(R.string.playlist_delete_dialog_title),
        text = playlistDeletionConfirmationText(stringResource(R.string.playlist_delete_confirmation), listOf(playlist)),
        confirmText = stringResource(R.string.common_action_delete),
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

@Composable
internal fun playlistDeletionConfirmationText(text: String, playlists: List<Playlist>): String {
    val context = LocalContext.current
    return if (playlists.any { it.youtubeDeletionId() != null } && playlistPushAllowed(context)) {
        text + "\n\n" + stringResource(R.string.playlist_deletion_youtube_confirmation)
    } else text
}

internal fun Playlist.youtubeDeletionId(): String? {
    if (!isYoutubePlaylist || !isEditable || playlistLinkKind(browseId) != PlaylistLinkKind.YouTubePlaylist) return null
    return browseId?.takeUnless { it.startsWith(MODIFIED_PREFIX) }
        ?.removePrefix("VL")?.takeUnless { it in setOf("LM", "SE") }
}

internal fun launchLocalPlaylistDeletion(
    context: Context,
    confirmedPlaylists: List<Playlist>,
    onDeleted: () -> Unit = {},
) {
    val playlistIds = confirmedPlaylists.map(Playlist::id).distinct()
    if (playlistIds.isEmpty()) return
    val appContext = context.applicationContext
    val confirmedRemoteIds = if (confirmedPlaylists.any { it.youtubeDeletionId() != null } && playlistPushAllowed(appContext)) {
        confirmedPlaylists.mapNotNull { playlist -> playlist.youtubeDeletionId()?.let { playlist.id to it } }.toMap()
    } else emptyMap()
    val owner = ProfileWorkOwner.capture(appContext) ?: return Toaster.e(R.string.playlist_deletion_failed)
    val account = playlistYouTubeAccount()
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        val deletion = PlaylistDeletion(appContext, owner, account, playlistIds, confirmedRemoteIds)
        try {
            if (confirmedRemoteIds.isEmpty()) deletion.delete(onDeleted)
            else youtubePlaylistMirrorLock.withLock { deletion.delete(onDeleted) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.tag("DeleteLocalPlaylists").e(error, "Playlist deletion failed")
            Toaster.e(R.string.playlist_deletion_failed)
        }
    }
}

private class PlaylistDeletion(
    private val appContext: Context,
    private val owner: ProfileStorageIdentity,
    private val account: YouTubeSession,
    private val playlistIds: List<Long>,
    private val confirmedRemoteIds: Map<Long, String>,
) {
    suspend fun delete(onDeleted: () -> Unit) {
        val accountKey = if (confirmedRemoteIds.isNotEmpty()) verifiedPlaylistMirrorAccountKey(account) else null
        val deleted = deleteRows(accountKey)
        if (!ProfileWorkOwner.isBound(appContext, owner)) return
        if (deleted.isEmpty()) {
            Toaster.e(R.string.playlist_deletion_failed)
            return
        }
        withContext(NzikDispatchers.UI) { onDeleted() }
        if (deleted.size < playlistIds.size) {
            Toaster.e(R.string.playlist_deletion_partial)
        } else {
            Toaster.s(R.string.playlist_deletion_local_success)
        }
        val remoteIds = deleted.filterNotNull().distinct()
        if (remoteIds.isEmpty() || !playlistPushAllowed(appContext)) return
        deleteRemote(remoteIds)
    }

    private suspend fun deleteRows(accountKey: String?): List<String?> = Database.awaitWriteBatch {
        if (!ProfileWorkOwner.isBound(appContext, owner)) return@awaitWriteBatch emptyList<String?>()
        val deletedRows = mutableListOf<String?>()
        transaction {
            for (id in playlistIds) {
                val playlist = playlistTable.findById(id).first() ?: continue
                // Read mirror ownership before the deletion cascades to its Room state.
                val remoteId = verifiedDeletionId(playlist, accountKey)
                if (playlistTable.delete(playlist) > 0) deletedRows += remoteId
            }
        }
        deletedRows
    }

    private suspend fun Database.verifiedDeletionId(playlist: Playlist, accountKey: String?): String? {
        val id = playlist.id
        val remoteId = confirmedRemoteIds[id]?.takeIf { it == playlist.youtubeDeletionId() }
        val state = remoteId?.let { playlistSourceStateTable.find(id) }
        return remoteId?.takeIf {
            state?.mirrorAccountKey == null ||
                (state.mirrorAccountKey == accountKey && state.mirrorPlaylistId == it)
        }
    }

    private suspend fun deleteRemote(remoteIds: List<String>) {
        var failed = false
        for (id in remoteIds) {
            if (!ProfileWorkOwner.isBound(appContext, owner)) return
            if (playlistYouTubeAccount() != account || !playlistPushAllowed(appContext) ||
                !isNetworkConnected(appContext)
            ) {
                failed = true
                break
            }
            val response = YtMusic.deletePlaylist(id)
            val error = response.exceptionOrNull()
            if (error is CancellationException) throw error
            if (response.isFailure) failed = true
        }
        if (failed) Toaster.e(R.string.playlist_deletion_remote_failed)
        else Toaster.s(R.string.playlist_deletion_remote_success)
    }
}
