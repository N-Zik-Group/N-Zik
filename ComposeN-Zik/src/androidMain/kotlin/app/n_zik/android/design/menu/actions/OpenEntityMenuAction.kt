package app.n_zik.android.design.menu.actions

import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.graph.COLLECTION_SOURCE_ONLY_ARGUMENT
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.app.navigation.options.NavRoutes

/** Opens the exact entity already represented by a menu, without duplicating its detail page. */
internal class OpenEntityMenuAction(
    private val navController: NavController,
    private val menuState: MenuState,
    private val destination: NavRoutes,
    private val entityId: String,
    @param:DrawableRes override val iconId: Int,
    @param:StringRes override val messageId: Int,
    private val route: String = "${destination.name}/${Uri.encode(entityId)}",
    private val onNavigate: () -> Unit = {},
) : MenuIcon, Descriptive {
    @get:Composable
    override val menuIconTitle: String
        get() = stringResource(messageId)

    override fun onShortClick() {
        navigateToMenuEntity(navController, menuState, destination, entityId, route, onNavigate)
    }
}

/** Publish the destination before dismissing the menu so the origin is never exposed while resolving a link. */
internal fun navigateToMenuEntity(
    navController: NavController,
    menuState: MenuState,
    destination: NavRoutes,
    entityId: String,
    route: String = "${destination.name}/${Uri.encode(entityId)}",
    onNavigate: () -> Unit = {},
    reopenCurrent: Boolean = false,
): Boolean {
    if (entityId.isBlank()) return false

    val current = navController.currentBackStackEntry
    val currentRoute = current?.destination?.route
    val arguments = current?.arguments?.takeIf { currentRoute?.startsWith("${destination.name}/") == true }
    val isLocalPlaylist = destination == NavRoutes.localPlaylist
    val currentId = if (isLocalPlaylist) arguments?.getLong("id")?.toString() else arguments?.getString("id")
    val sameSource = if (isLocalPlaylist) {
        val currentOnDevice = arguments?.getBoolean("onDevice") == true
        currentOnDevice == Uri.parse(route).getBooleanQueryParameter("onDevice", false)
    } else true
    val shouldNavigate = (reopenCurrent && arguments?.getBoolean(COLLECTION_SOURCE_ONLY_ARGUMENT) != true) ||
        !sameSource || !isCurrentMenuEntity(destination, entityId, currentRoute, currentId)
    if (!menuState.openDestination { if (shouldNavigate) navController.navigate(route) }) return false
    onNavigate()
    menuState.hide()
    return true
}

/** Reveals the opened destination below its owning overlay only after navigation succeeds. */
internal fun MenuState.openDestination(
    reportFailure: () -> Unit = { Toaster.e(R.string.common_load_failed) },
    navigate: () -> Unit,
): Boolean {
    val reveal = onDestinationOpened
    try {
        navigate()
    } catch (error: RuntimeException) {
        if (error !is IllegalArgumentException && error !is IllegalStateException) throw error
        Timber.tag("MenuNavigation").w(error, "Could not open the menu destination")
        reportFailure()
        return false
    }
    reveal?.invoke()
    return true
}

internal fun MenuState.isCurrentMenu(key: Int): Boolean = isDisplayed && transitionKey == key

internal fun isCurrentMenuEntity(
    destination: NavRoutes,
    entityId: String,
    currentRoute: String?,
    currentEntityId: String?,
): Boolean = currentEntityId == entityId && currentRoute?.startsWith("${destination.name}/") == true
