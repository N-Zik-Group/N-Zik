package app.n_zik.android.feature.library.playlists.local.screen.actions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.ConfirmDialog
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.design.helpers.toast.ToastRelay
import app.n_zik.android.core.coroutines.NzikDispatchers

internal class ShufflePlaylistPositions private constructor(
    activeState: MutableState<Boolean>,
    busyState: MutableState<Boolean>,
    private val available: State<Boolean>,
    private val menuState: MenuState,
    private val playlistId: Long,
    private val owner: ProfileStorageIdentity?,
): ConfirmDialog, MenuIcon, Descriptive {

    companion object {
        @Composable
        operator fun invoke(playlistId: Long, owner: ProfileStorageIdentity?, available: Boolean): ShufflePlaylistPositions =
            ShufflePlaylistPositions(
                remember(playlistId, owner) { mutableStateOf(false) },
                remember(playlistId, owner) { mutableStateOf(false) },
                rememberUpdatedState(available),
                LocalMenuState.current,
                playlistId,
                owner,
            )
    }

    override val confirmationTitle: String
        @Composable get() = stringResource(R.string.playlist_action_shuffle_positions)
    override val confirmationAction: String
        @Composable get() = stringResource(R.string.player_action_shuffle)

    override val messageId: Int = R.string.playlist_action_shuffle_positions
    override val iconId: Int = R.drawable.position
    override val dialogTitle: String
        @Composable
        get() = stringResource( R.string.playlist_shuffle_positions_confirmation )
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override var isActive: Boolean by activeState
    private var busy by busyState
    override val isEnabled: Boolean get() = owner != null && available.value && !busy

    override fun onShortClick() {
        if (isEnabled) super.onShortClick()
    }

    override fun onConfirm() {
        onDismiss()
        val currentOwner = owner ?: return
        if (busy) return
        if (!available.value) {
            Toaster.i(R.string.playlist_shuffle_positions_not_enough_songs)
            return
        }
        val menuKey = menuState.transitionKey
        busy = true
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            try {
                val count = Shuffler.positions(playlistId, currentOwner)
                if (count < 2) {
                    Toaster.i(R.string.playlist_shuffle_positions_not_enough_songs)
                } else {
                    ToastRelay.successWithPlural(
                        R.plurals.playlist_positions_shuffled_count,
                        R.string.playlist_positions_shuffled,
                        count,
                    )
                    if (menuState.isCurrentMenu(menuKey)) menuState.hide()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ShufflePlaylistPositions").e(error, "Unable to shuffle playlist positions")
                Toaster.e(R.string.common_error_title)
            } finally {
                busy = false
            }
        }
    }
}
