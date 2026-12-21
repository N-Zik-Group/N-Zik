package app.n_zik.android.components.ui.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import app.n_zik.android.components.glass.dialog.GlassDialogOverlayHost
import app.n_zik.android.components.glass.overlay.GlassMenuHostState
import app.n_zik.android.components.glass.overlay.GlassOverlayHost
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.glassContentCaptureEnabled
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.glass.toast.GlassToastHost
import app.n_zik.android.components.glass.toast.GlassToastOverlayScene
import app.n_zik.android.components.menu.entries.menuPageInteraction
import app.n_zik.android.components.menu.state.LocalMenuBack
import app.n_zik.android.components.menu.state.LocalMenuEntry
import app.n_zik.android.components.menu.state.LocalMenuScrollState
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.theme.AppearanceMenuSheet
import app.n_zik.android.core.navigation.screenEnter
import app.n_zik.android.core.navigation.screenExit
import app.n_zik.android.core.navigation.screenPopEnter
import app.n_zik.android.core.navigation.screenPopExit
import app.n_zik.android.enums.appearance.TransitionEffect
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.transitionEffectKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppAppearanceMenu(menuState: MenuState, menuSheetState: SheetState) {
    val transitionEffect = rememberPreference(transitionEffectKey, TransitionEffect.Fade).value
    AppearanceMenuSheet(
        showSheet = menuState.isDisplayed,
        onDismissRequest = menuState::hide,
        sheetState = menuSheetState,
    ) {
        MenuStackContent(menuState, transitionEffect)
    }
}

@Composable
internal fun MenuStackContent(menuState: MenuState, transitionEffect: TransitionEffect) {
    BackHandler(enabled = menuState.isDisplayed && menuState.canGoBack) {
        menuState.pop()
    }
    AnimatedContent(
        targetState = menuState.presentationState,
        transitionSpec = {
            val returning = (targetState.second?.depth ?: 0) < (initialState.second?.depth ?: 0)
            if (returning) {
                screenPopEnter(transitionEffect) togetherWith screenPopExit(transitionEffect)
            } else {
                screenEnter(transitionEffect) togetherWith screenExit(transitionEffect)
            }
        },
        label = "MenuContentTransition"
    ) { target ->
        val entry = target.second
        val active = menuState.isDisplayed && menuState.presentationState.second === entry
        Box(modifier = Modifier.fillMaxWidth().menuPageInteraction(active)) {
            if (entry != null) {
                val back = remember(menuState, entry) {
                    if (entry.hasPrevious || entry.onReturn != null) {
                        {
                            if (menuState.isDisplayed && menuState.presentationState.second === entry) {
                                menuState.pop()
                            }
                        }
                    } else null
                }
                CompositionLocalProvider(
                    LocalMenuScrollState provides entry.scrollState,
                    LocalMenuBack provides back,
                    LocalMenuEntry provides entry,
                ) {
                    entry.content()
                }
            }
        }
    }
}

@Composable
internal fun AppGlassOverlayScene(
    host: GlassMenuHostState,
    toastNeedsLiveBackdrop: Boolean,
    onToastPresenceChanged: (Boolean) -> Unit,
    windowsInsets: WindowInsets,
) {
    val toastGlass = rememberGlassSettings(GlassScope.Toast)
    GlassToastOverlayScene(
        backdrop = host.modalBackdrop,
        captureOverlays = toastNeedsLiveBackdrop &&
            toastGlass.usesGlassMaterial(GlassArea.Menus) &&
            glassContentCaptureEnabled(toastGlass) &&
            (host.dialogs.hasDialogs || host.entry != null),
        overlays = {
            GlassDialogOverlayHost(host)
            // Draw anchored glass menus above both navigation and the player.
            GlassOverlayHost(host)
        },
    ) { toastBackdrop ->
        GlassToastHost(
            backdrop = toastBackdrop,
            onPresenceChanged = onToastPresenceChanged,
            bottomInset = with(LocalDensity.current) {
                windowsInsets.getBottom(this).toDp()
            },
        )
    }
}
