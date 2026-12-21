package app.n_zik.android.feature.library.artists.screen.catalog

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl

@Composable
internal fun artistLibraryToolbarAction(
    action: ToolbarControl,
    icon: Int = action.icon,
    label: Int = action.label,
    enabled: Boolean = true,
    dismissOnClick: Boolean = true,
    onClick: () -> Unit = {},
): MenuIcon {
    val menuState = LocalMenuState.current
    return object : MenuIcon, Descriptive {
        override val iconId = icon
        override val messageId = label
        override val isEnabled = enabled
        override val color: Color
            @Composable get() = if (isEnabled) colorPalette().text else colorPalette().textDisabled
        override val menuIconTitle: String
            @Composable get() = stringResource(messageId)

        override fun onShortClick() {
            if (isEnabled) {
                if (dismissOnClick) menuState.hide()
                onClick()
            }
        }
    }
}
