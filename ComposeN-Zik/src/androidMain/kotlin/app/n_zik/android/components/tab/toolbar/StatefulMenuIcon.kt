package app.n_zik.android.components.tab.toolbar

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.tab.toolbar.Descriptive
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.ui.styling.colorPalette

/** Live stateful actions keep their menu open unless a one-shot action explicitly dismisses it. */
open class StatefulMenuIcon(
    private val menuState: MenuState,
    override val messageId: Int,
    private val readActive: () -> Boolean,
    private val readIcon: () -> Int,
    private val readTitle: () -> Int,
    private val performAction: () -> Unit,
    private val closeMenuAfterAction: Boolean = false,
) : MenuIcon, Descriptive {
    val active: Boolean get() = readActive()
    override val menuToggleState: Boolean get() = active
    override val iconId: Int get() = readIcon()
    @get:StringRes
    internal val titleRes: Int get() = readTitle()

    override val color: Color
        @Composable get() = if (active) colorPalette().accent else colorPalette().text
    override val menuIconTitle: String
        @Composable get() = stringResource(titleRes)

    override fun onShortClick() {
        performAction()
        if (closeMenuAfterAction) menuState.hide()
    }

    override fun onLongClick() = Toaster.i(titleRes)
}
