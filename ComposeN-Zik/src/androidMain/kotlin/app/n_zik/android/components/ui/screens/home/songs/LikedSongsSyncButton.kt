package app.n_zik.android.components.ui.screens.home.songs

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.components.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.tab.toolbar.Descriptive
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.core.sync.LikedSongsImportOwner
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.sync.runLikedSongsToolbarAction

@Composable
internal fun likedSongsSyncButton(
    captureOwner: (Context) -> LikedSongsImportOwner? = LikedSongsImportOwner.Companion::capture,
    applyAction: suspend (LikedSongsImportOwner?, Boolean) -> Unit = ::runLikedSongsToolbarAction,
): MenuIcon {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val coroutineScope = rememberCoroutineScope()
    var pendingRemoval by remember { mutableStateOf<LikedSongsImportOwner?>(null) }
    AboveMenuDialogPresence(menuState, target = pendingRemoval) { owner ->
        ConfirmationDialog(
            title = stringResource(R.string.library_favorites_action_remove),
            confirmText = stringResource(R.string.common_action_remove),
            text = stringResource(R.string.sync_likes_remove_local_confirmation),
            onDismiss = { pendingRemoval = null },
            onConfirm = {
                if (pendingRemoval == owner) {
                    pendingRemoval = null
                    coroutineScope.launch(NzikDispatchers.DATA) { applyAction(owner, true) }
                }
            },
        )
    }

    return object : MenuIcon, Descriptive {
        override val iconId: Int = R.drawable.sync
        override val messageId: Int = R.string.sync_likes
        @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
        override fun onShortClick() {
            val owner = captureOwner(context)
            coroutineScope.launch(NzikDispatchers.DATA) { applyAction(owner, false) }
        }
        override fun onLongClick() {
            val owner = captureOwner(context)
            if (owner == null) Toaster.e(R.string.sync_failed) else pendingRemoval = owner
        }
        override val menuLongClick: (() -> Unit) get() = ::onLongClick
        @get:Composable
        override val menuLongClickLabel: String get() = stringResource(R.string.library_favorites_action_remove)
    }
}
