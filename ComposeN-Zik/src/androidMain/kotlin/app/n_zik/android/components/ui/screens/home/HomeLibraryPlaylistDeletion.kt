package app.n_zik.android.components.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.AboveMenuDialogPresence
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.components.playlist.playlistDeletionConfirmationText
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.models.Playlist
import app.n_zik.android.ui.components.MenuState

internal data class HomeLibraryPlaylistDeletion(
    val playlists: List<Playlist>,
    val hasSelection: Boolean,
    val owner: ProfileStorageIdentity,
)

@Composable
internal fun HomeLibraryPlaylistDeletionConfirmation(
    menuState: MenuState,
    target: HomeLibraryPlaylistDeletion?,
    onDismiss: () -> Unit,
    onConfirm: (HomeLibraryPlaylistDeletion) -> Unit,
) {
    AboveMenuDialogPresence(menuState, target = target) { deletion ->
        val (itemsToDelete, hasSelection) = deletion
        val text = if (hasSelection) {
            pluralStringResource(R.plurals.playlist_delete_selected_confirmation_count, itemsToDelete.size, itemsToDelete.size)
        } else {
            pluralStringResource(R.plurals.playlist_delete_all_confirmation_count, itemsToDelete.size, itemsToDelete.size)
        }
        ConfirmationDialog(
            title = stringResource(R.string.playlist_delete_multiple_dialog_title),
            confirmText = stringResource(R.string.common_action_delete),
            text = playlistDeletionConfirmationText(text, itemsToDelete),
            onDismiss = onDismiss,
            onConfirm = { onConfirm(deletion) },
        )
    }
}
