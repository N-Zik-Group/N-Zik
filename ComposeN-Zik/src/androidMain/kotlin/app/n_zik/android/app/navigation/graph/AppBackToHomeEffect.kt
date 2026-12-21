package app.n_zik.android.app.navigation.graph

import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController

import app.n_zik.android.app.navigation.policy.SettingsBackNavigation
import app.n_zik.android.app.navigation.options.NavRoutes

@Composable
internal fun AppBackToHomeEffect(
    navController: NavHostController,
    settingsBackNavigation: SettingsBackNavigation,
    currentEntry: NavBackStackEntry?,
    interceptBackToHome: Boolean,
) {
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val lifecycleOwner = LocalLifecycleOwner.current

    val backCallback = remember(navController, settingsBackNavigation) {
        object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                if (!settingsBackNavigation.handleBack()) {
                    navController.popBackStack(NavRoutes.home.name, inclusive = false)
                }
            }
        }
    }

    backCallback.isEnabled = interceptBackToHome

    LaunchedEffect(currentEntry, interceptBackToHome) {
        if (interceptBackToHome) {
            backCallback.remove()
            backDispatcher?.addCallback(lifecycleOwner, backCallback)
        } else {
            backCallback.remove()
        }
    }

    DisposableEffect(lifecycleOwner, backDispatcher) {
        onDispose { backCallback.remove() }
    }
}
