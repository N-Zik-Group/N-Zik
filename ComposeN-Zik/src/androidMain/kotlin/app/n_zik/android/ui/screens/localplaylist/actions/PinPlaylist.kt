package app.n_zik.android.ui.screens.localplaylist.actions


import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.components.tab.toolbar.Descriptive
import app.n_zik.android.components.tab.toolbar.DynamicColor
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.metadata.PINNED_PREFIX
import app.n_zik.android.models.Playlist

class PinPlaylist(
    private val readPlaylist: () -> Playlist?,
): MenuIcon, DynamicColor, Descriptive {
    constructor(playlist: Playlist?) : this({ playlist })

    val playlist: Playlist? get() = readPlaylist()

    companion object {
        @Composable
        operator fun invoke( playlist: Playlist ) = PinPlaylist(playlist)
    }

    override val iconId: Int = R.drawable.pin_filled
    override val messageId: Int = R.string.playlist_action_toggle_pinned
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override var isFirstColor: Boolean
        get() = playlist?.name?.startsWith( PINNED_PREFIX, true ) == true
        set(value) =
            throw UnsupportedOperationException("Please use Database.playlistTable.togglePin(playlistId) instead!")

    override val menuToggleState: Boolean get() = isFirstColor

    override fun onShortClick() = Database.asyncTransaction {
        val playlistId = playlist?.id ?: return@asyncTransaction
        playlistTable.togglePin( playlistId )
    }
}
