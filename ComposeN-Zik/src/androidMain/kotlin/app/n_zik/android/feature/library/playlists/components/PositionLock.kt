package app.n_zik.android.feature.library.playlists.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.DualIcon
import app.n_zik.android.app.navigation.tabs.toolbar.DynamicColor
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.helpers.toast.Toaster

class PositionLock(
    colorState: MutableState<Boolean>
): MenuIcon, DualIcon, DynamicColor, Descriptive {

    constructor( sortOrder: SortOrder ): this(mutableStateOf( sortOrder == SortOrder.Ascending ))
    constructor(): this(mutableStateOf( true ))

    override val secondIconId: Int = R.drawable.unlocked
    override val iconId: Int = R.drawable.locked
    override val messageId: Int = R.string.playlist_reorder_lock_toggle_label
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    // This is inverted, first icon is locked icon
    override var isFirstIcon: Boolean by mutableStateOf( true )
    override var isFirstColor: Boolean by colorState
    override val menuToggleState: Boolean get() = isLocked()

    // Guest lock (spec-listen-together-guest-lock-hardening): the reorder lock ("cadena") is a
    // host-owned stateful control — a locked guest sees it grayed (disabled) and can never toggle

    // it. The queue keeps it forced-on while locked (see Queue.kt).
    override val isEnabled: Boolean
        get() = !listenTogetherGuestLock.value

    fun isLocked(): Boolean = isFirstIcon

    override fun onShortClick() {
        // Guest lock: the reorder lock cannot be toggled by a guest (defense in depth — the
        // toolbar button is already disabled via [isEnabled]).
        if( listenTogetherGuestLock.value ) return
        if( !isFirstColor )
            Toaster.e( R.string.playlist_reorder_ascending_sort_required_message )
        else
            isFirstIcon = !isFirstIcon
    }
}
