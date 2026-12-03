package app.n_zik.android.ui.screens.localplaylist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.components.playlist.launchLocalPlaylistDeletion
import app.n_zik.android.components.playlist.playlistDeletionConfirmationText
import app.n_zik.android.components.playlist.removeStoredPlaylistSongs
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.models.Playlist
import app.n_zik.android.utils.coroutines.NzikDispatchers

@Immutable
internal data class LocalPlaylistDeletionTarget(
    val playlist: Playlist,
    val songIds: List<String>?,
    val owner: ProfileStorageIdentity,
    val completeSelection: () -> Unit,
)

@Composable
internal fun LocalPlaylistDeletionConfirmation(
    target: LocalPlaylistDeletionTarget,
    membershipEditable: State<Boolean>,
    coroutineScope: CoroutineScope,
    navController: NavController,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val songIds = target.songIds
    val hasSelection = songIds != null
    val text = if (songIds != null) {
        stringResource(R.string.playlist_remove_songs_confirmation, songIds.size)
    } else {
        playlistDeletionConfirmationText(
            stringResource(R.string.playlist_delete_confirmation), listOf(target.playlist),
        )
    }
    ConfirmationDialog(
        title = stringResource(if (hasSelection) R.string.playlist_action_remove_songs else R.string.playlist_delete_dialog_title),
        confirmText = stringResource(if (hasSelection) R.string.common_action_remove else R.string.common_action_delete),
        text = text,
        onDismiss = onDismiss,
        onConfirm = {
            onDismiss()
            val owner = target.owner
            if (!ProfileWorkOwner.isBound(context, owner)) return@ConfirmationDialog
            if (songIds != null) {
                if (!membershipEditable.value) return@ConfirmationDialog
                coroutineScope.launch(NzikDispatchers.DATA) {
                    val result = removeStoredPlaylistSongs(target.playlist, songIds, owner)
                    withContext(NzikDispatchers.UI) {
                        if (!ProfileWorkOwner.isBound(context, owner)) return@withContext
                        if (result.removed > 0) {
                            Toaster.s(context.getString(
                                R.string.playlist_remove_songs_success_format,
                                context.getString(R.string.common_delete_success),
                                result.removed,
                            ))
                        }
                        if (result.failed > 0) Toaster.e(R.string.playlist_remove_songs_failed)
                        else if (result.removed > 0) target.completeSelection()
                    }
                }
            } else {
                val origin = navController.currentBackStackEntry
                launchLocalPlaylistDeletion(context, listOf(target.playlist)) {
                    if (navController.currentBackStackEntry === origin &&
                        origin?.lifecycle?.currentState == Lifecycle.State.RESUMED
                    ) navController.popBackStack()
                }
            }
        }
    )
}
