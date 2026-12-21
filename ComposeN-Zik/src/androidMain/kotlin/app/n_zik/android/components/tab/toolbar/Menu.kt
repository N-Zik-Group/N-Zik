package app.n_zik.android.components.tab.toolbar

import androidx.compose.runtime.Composable
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.enums.appearance.MenuStyle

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


