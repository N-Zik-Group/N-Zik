package app.n_zik.android.app.navigation.tabs.toolbar

import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.state.LocalMenuEntry
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.header.TabToolBar
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.rememberPreference

class EllipsisMenuComponent private constructor(
    private val buttons: () -> List<Button>,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>
) : Menu, Icon {

    companion object {
        @JvmStatic
        @Composable
        fun init(items: () -> List<Button>): EllipsisMenuComponent {
            val currentItems = rememberUpdatedState(items)
            return EllipsisMenuComponent(
                { currentItems.value() },
                LocalMenuState.current,
                rememberPreference(menuStyleKey, MenuStyle.List),
            )
        }
    }

    override val iconId: Int = R.drawable.ellipsis_horizontal

    override var menuStyle: MenuStyle by styleState

    override fun onShortClick() {
        if (buttons().any { it is MenuIcon }) openMenu()
    }

    @Composable
    override fun ToolBarButton() {
        val label = stringResource(R.string.common_menu_label)
        TabToolBar.Icon(icon, contentDescription = label, onClick = ::onShortClick)
    }

    @Composable
    override fun ListMenu() {
        ListMenu.Menu {
            buttons().filterIsInstance<MenuIcon>().forEach { it.ListMenuItem() }
        }
    }

    @Composable
    override fun GridMenu() {
        GridMenu.Menu {
            items(buttons().filterIsInstance<MenuIcon>(), key = Button::hashCode) { it.GridMenuItem() }
        }
    }

    @Composable
    override fun MenuComponent() {
        val entry = LocalMenuEntry.current
        val hasActions = buttons().any { it is MenuIcon }
        val active = entry != null && menuState.isDisplayed && menuState.presentationState.second === entry
        LaunchedEffect(entry, active, hasActions) {
            if (active && !hasActions && menuState.isDisplayed && menuState.presentationState.second === entry) {
                menuState.pop()
            }
        }
        if( menuStyle == MenuStyle.Grid )
            GridMenu()
        else
            ListMenu()
    }
}
