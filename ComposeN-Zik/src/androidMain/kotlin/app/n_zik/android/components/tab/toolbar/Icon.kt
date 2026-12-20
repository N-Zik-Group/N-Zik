package app.n_zik.android.components.tab.toolbar

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.components.navigation.header.TabToolBar

interface Icon: Button {

    @get:DrawableRes
    val iconId: Int
    val color: Color
        @Composable
        get() = colorPalette().text
    val sizeDp: Dp
        get() = TabToolBar.TOOLBAR_ICON_SIZE
    val icon: Painter
        @Composable
        get() = painterResource( this.iconId )
    val modifier: Modifier
        get() = Modifier
    val isEnabled: Boolean
        get() = true

    fun onShortClick()

    @Composable
    override fun ToolBarButton() {
        val menuIcon = this as? MenuIcon
        val label = menuIcon?.menuIconTitle
        val stateSemantics = menuIcon?.controlStateSemantics() ?: Modifier
        val holdAction = menuIcon?.menuLongClick ?: (this as? Clickable)?.let { it::onLongClick }
        if (holdAction != null)
            TabToolBar.Icon(
                icon,
                color,
                sizeDp,
                isEnabled,
                modifier,
                this::onShortClick,
                holdAction,
                contentDescription = label,
                stateSemantics = stateSemantics,
                onLongClickLabel = menuIcon?.menuLongClickLabel,
            )
        else
            TabToolBar.Icon(
                icon,
                color,
                sizeDp,
                isEnabled,
                modifier,
                contentDescription = label,
                stateSemantics = stateSemantics,
                onClick = this::onShortClick,
            )
    }
}


