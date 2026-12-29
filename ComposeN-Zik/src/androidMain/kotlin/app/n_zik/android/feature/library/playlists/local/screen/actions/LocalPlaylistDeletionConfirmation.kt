package app.n_zik.android.feature.library.playlists.local.screen.actions

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.Dialog
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.playlists.components.PlaylistRemovalResult
import app.n_zik.android.feature.library.playlists.components.canOfferPlaylistDeleteAction
import app.n_zik.android.feature.library.playlists.components.launchLocalPlaylistDeletion
import app.n_zik.android.feature.library.playlists.components.playlistDeletionConfirmationText
import app.n_zik.android.feature.library.playlists.components.removeStoredPlaylistSongs
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song

/** Owns the screen's delete toolbar action and its confirmation target. */
internal class LocalPlaylistDeletionAction private constructor(
    private val context: Context,
    private val playlist: Playlist?,
    private val actionSongs: () -> List<Song>,
    private val storedSongIds: Set<String>,
    private val itemSelector: ItemSelector<Song>,
    private val membershipEditable: State<Boolean>,
    private val menuState: MenuState,
    private val coroutineScope: CoroutineScope,
    private val navController: NavController,
    visibleState: MutableState<Boolean>,
    private val target: MutableState<LocalPlaylistDeletionTarget?>,
) : MenuIcon, Descriptive, Dialog {
    companion object {
        @Composable
        operator fun invoke(
            playlistId: Long,
            playlist: Playlist?,
            storedSongs: List<Song>,
            actionSongs: () -> List<Song>,
            itemSelector: ItemSelector<Song>,
            membershipEditable: State<Boolean>,
            menuState: MenuState,
            coroutineScope: CoroutineScope,
            navController: NavController,
        ): LocalPlaylistDeletionAction = LocalPlaylistDeletionAction(
            LocalContext.current,
            playlist,
            actionSongs,
            remember(storedSongs) { storedSongs.mapTo(HashSet(), Song::id) },
            itemSelector,
            membershipEditable,
            menuState,
            coroutineScope,
            navController,
            remember { mutableStateOf(false) },
            remember(playlistId) { mutableStateOf(null) },
        )
    }

    override val iconId: Int = R.drawable.trash
    override val messageId: Int
        get() = if (itemSelector.isActive) R.string.playlist_action_remove_songs else R.string.common_action_delete
    override val menuIconTitle: String
        @Composable get() = stringResource(messageId)
    override val dialogTitle: String
        @Composable get() = stringResource(messageId)
    override var isActive: Boolean by visibleState

    private fun selectedStoredIds(): List<String> =
        actionSongs().mapNotNull { song -> song.id.takeIf(storedSongIds::contains) }

    fun toolbarAction(): MenuIcon = itemSelector.guard(this) {
        val selectionActive = itemSelector.isActive
        canOfferPlaylistDeleteAction(playlist, selectionActive, selectionActive && selectedStoredIds().isNotEmpty())
    }

    override fun onShortClick() {
        val playlist = playlist ?: return
        val owner = ProfileWorkOwner.capture(context) ?: return
        val selectionActive = itemSelector.isActive
        val ids = if (selectionActive) selectedStoredIds() else null
        if (!canOfferPlaylistDeleteAction(playlist, selectionActive, !ids.isNullOrEmpty())) return
        target.value = LocalPlaylistDeletionTarget(playlist, ids, owner, itemSelector.captureSelectionCompletion())
        isActive = true
    }

    @Composable
    override fun Render() {
        AboveMenuDialogPresence(menuState, visible = isActive) {
            val opening = target.value ?: return@AboveMenuDialogPresence
            LocalPlaylistDeletionConfirmation(
                target = opening,
                membershipEditable = membershipEditable,
                coroutineScope = coroutineScope,
                navController = navController,
                onDismiss = { isActive = false },
            )
        }
    }
}

@Immutable
private data class LocalPlaylistDeletionTarget(
    val playlist: Playlist,
    val songIds: List<String>?,
    val owner: ProfileStorageIdentity,
    val completeSelection: () -> Unit,
)

@Composable
private fun LocalPlaylistDeletionConfirmation(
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
                        target.reportRemoval(context, result)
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

private fun LocalPlaylistDeletionTarget.reportRemoval(context: Context, result: PlaylistRemovalResult) {
    if (!ProfileWorkOwner.isBound(context, owner)) return
    if (result.removed > 0) {
        Toaster.s(context.getString(
            R.string.playlist_remove_songs_success_format,
            context.getString(R.string.common_delete_success),
            result.removed,
        ))
    }
    if (result.failed > 0) Toaster.e(R.string.playlist_remove_songs_failed)
    else if (result.removed > 0) completeSelection()
}
