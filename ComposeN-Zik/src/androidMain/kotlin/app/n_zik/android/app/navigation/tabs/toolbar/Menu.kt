package app.n_zik.android.app.navigation.tabs.toolbar

import androidx.compose.runtime.Composable
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.theme.options.MenuStyle

interface Menu {

    val menuState: MenuState

    var menuStyle:MenuStyle

    @Composable
    fun ListMenu()

    @Composable
    fun GridMenu()

    @Composable
    fun MenuComponent()

    fun openMenu() = menuState.display { MenuComponent() }
}
