package app.n_zik.android.design.dialog.common.actions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.ConfirmDialog
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon

abstract class DeleteDialog protected constructor(
    protected val activeState: MutableState<Boolean>,
    protected val menuState: MenuState
): ConfirmDialog, MenuIcon, Descriptive {

    override val iconId: Int = R.drawable.trash
    override val messageId: Int = R.string.common_action_delete
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override var isActive: Boolean = activeState.value
        set(value) {
            activeState.value = value
            field = value
        }

    override fun onShortClick() = super.onShortClick()
}
