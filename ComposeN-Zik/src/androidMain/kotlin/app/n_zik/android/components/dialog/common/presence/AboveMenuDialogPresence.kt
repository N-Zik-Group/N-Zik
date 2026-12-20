package app.n_zik.android.components.dialog.common.presence

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import app.n_zik.android.components.dialog.common.frame.Dialog
import app.n_zik.android.components.dialog.common.frame.LocalRequireNativeDialogWindow
import app.n_zik.android.components.glass.dialog.canHostGlassMenuSheet
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.policy.glassRenderer
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.tab.toolbar.Dialog as ToolbarDialog

@Composable
internal fun AboveMenuDialogPresence(
    menuState: MenuState,
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    DialogPresence(visible = visible) {
        AboveMenuDialogWindow(menuState, content)
    }
}

@Composable
internal fun <T : Any> AboveMenuDialogPresence(
    menuState: MenuState,
    target: T?,
    content: @Composable (T) -> Unit,
) {
    DialogPresence(target = target) { payload ->
        AboveMenuDialogWindow(menuState) { content(payload) }
    }
}

@Composable
internal fun Dialog.RenderAboveMenu(menuState: MenuState) {
    AboveMenuDialogPresence(menuState, visible = isActive) { Render() }
}

@Composable
internal fun ToolbarDialog.RenderAboveMenu(menuState: MenuState) {
    AboveMenuDialogPresence(menuState, visible = isActive) { Render() }
}

@Composable
private fun AboveMenuDialogWindow(menuState: MenuState, content: @Composable () -> Unit) {
    val glass = rememberGlassSettings()
    val host = LocalGlassMenuHost.current
    val sameWindow = host?.dialogs?.windowRoot === LocalView.current.rootView
    val menuSharesActivityWindow = canHostGlassMenuSheet(glass, glassRenderer(glass), sameWindow && host?.backdrop != null)
    val requiresNativeDialog = LocalRequireNativeDialogWindow.current ||
        (menuState.isDisplayed && !menuSharesActivityWindow)
    val nativeDialog = remember { requiresNativeDialog }
    CompositionLocalProvider(LocalRequireNativeDialogWindow provides nativeDialog, content = content)
}
