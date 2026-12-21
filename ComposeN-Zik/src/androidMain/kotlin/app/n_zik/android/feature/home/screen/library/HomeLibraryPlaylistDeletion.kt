package app.n_zik.android.feature.home.screen.library

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.playlists.components.launchLocalPlaylistDeletion
import app.n_zik.android.feature.library.playlists.components.playlistDeletionConfirmationText
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview

internal data class HomeLibraryPlaylistDeletion(
    val playlists: List<Playlist>,
    val hasSelection: Boolean,
    val owner: ProfileStorageIdentity,
)

internal fun homeLibraryPlaylistDeletionAction(
    context: Context,
    itemSelector: ItemSelector<PlaylistPreview>,
    actionTargets: () -> List<PlaylistPreview>,
    pendingDeletion: MutableState<HomeLibraryPlaylistDeletion?>,
): MenuIcon = object : MenuIcon, Descriptive {
    override val iconId: Int = R.drawable.trash
    override val messageId: Int = R.string.playlist_action_delete_selected
    @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
    override fun onShortClick() {
        if (pendingDeletion.value != null) return
        val playlists = actionTargets().map { it.playlist }
        val owner = ProfileWorkOwner.capture(context) ?: return
        if (playlists.isNotEmpty()) {
            pendingDeletion.value = HomeLibraryPlaylistDeletion(playlists, itemSelector.isActive, owner)
        }
    }
}

@Composable
internal fun HomeLibraryPlaylistDeletionConfirmation(
    menuState: MenuState,
    pendingDeletion: MutableState<HomeLibraryPlaylistDeletion?>,
    context: Context,
    itemSelector: ItemSelector<PlaylistPreview>,
) {
    AboveMenuDialogPresence(menuState, target = pendingDeletion.value) { deletion ->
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
            onDismiss = { pendingDeletion.value = null },
            onConfirm = {
                val owner = deletion.owner
                if (pendingDeletion.value == deletion && itemSelector.isActive == hasSelection &&
                    ProfileWorkOwner.isBound(context, owner)
                ) {
                    val finishSelection = itemSelector.captureSelectionCompletion()
                    pendingDeletion.value = null
                    launchLocalPlaylistDeletion(context, itemsToDelete, onDeleted = finishSelection)
                }
            },
        )
    }
}
