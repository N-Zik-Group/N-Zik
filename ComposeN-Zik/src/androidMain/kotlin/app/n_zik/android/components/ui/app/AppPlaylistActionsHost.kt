package app.n_zik.android.components.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.n_zik.android.components.dialog.playlist.ImportPlaylistFormatDialog
import app.n_zik.android.components.menu.playlist.PlaylistActionsRequest
import app.n_zik.android.components.menu.playlist.PlaylistImportAddDialog
import app.n_zik.android.components.menu.state.MenuState

@Composable
internal fun AppPlaylistActionsHost(
    menuState: MenuState,
    playlistActionsState: MutableState<PlaylistActionsRequest?>,
    importMenu: ImportPlaylistFormatDialog,
) {
    var playlistActions by playlistActionsState
    val activePlaylistActions = playlistActions
    LaunchedEffect(activePlaylistActions, menuState.isDisplayed) {
        if (activePlaylistActions?.parentMenu != null && !menuState.isDisplayed) {
            playlistActions = null
        }
    }
    PlaylistImportAddDialog(
        menuState = menuState,
        visible = activePlaylistActions?.isOnSource(menuState) == true && !importMenu.isOpen,
        canAdd = playlistActions?.openPicker != null,
        canImport = playlistActions?.canImportFiles == true,
        onDismiss = { playlistActions = null },
        onImport = { importMenu.open { playlistActions = null } },
        onAdd = {
            val request = playlistActions
            if (request?.parentMenu == null) playlistActions = null
            val onReturn = if (request != null && request.parentMenu == null) {
                { playlistActions = request }
            } else null
            request?.openPicker?.invoke(onReturn)
        },
    )
}
