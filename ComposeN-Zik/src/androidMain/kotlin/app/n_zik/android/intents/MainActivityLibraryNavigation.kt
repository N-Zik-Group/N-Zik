package app.n_zik.android.intents

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withStarted
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.components.player.presentMiniplayerThenExpand
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.ui.screens.player.PlayerSheetState
import app.n_zik.android.utils.coroutines.NzikDispatchers

@Composable
internal fun DeliverHomeTabShortcut(
    navController: NavController,
    action: String?,
    tab: Int,
    delivery: Long,
    currentRoute: String?,
    onUnknownAction: () -> Unit,
) {
    LaunchedEffect(action, delivery, currentRoute) {
        if (action == null) return@LaunchedEffect
        if (tab == -1) {
            onUnknownAction()
        } else if (currentRoute != null && !currentRoute.startsWith(NavRoutes.home.name)) {
            // Home consumes the shortcut once it is back on the screen.
            if (!navController.popBackStack(NavRoutes.home.name, inclusive = false)) {
                navController.navigate(NavRoutes.home.name) { launchSingleTop = true }
            }
        }
    }
}

@Composable
internal fun DeliverRewindTargets(
    lifecycle: Lifecycle,
    navController: NavController,
    deck: Pair<Int, Int>?,
    playlist: RewindPlaylistNotificationTarget?,
    delivery: Long,
    navigationReady: Boolean,
    onDeckDelivered: () -> Unit,
    onPlaylistDelivered: () -> Unit,
) {
    val context = LocalContext.current
    DeliverRouteWhenReady(lifecycle, navController, deck?.let { rewindDeckRoute(it.first, it.second) },
        delivery, navigationReady, onDeckDelivered)
    LaunchedEffect(playlist, delivery, navigationReady) {
        if (!navigationReady || playlist == null) return@LaunchedEffect
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
        navController.currentBackStackEntryFlow.first()
        val owner = playlist.owner ?: ProfileWorkOwner.capture(context)
        val id = withContext(NzikDispatchers.DATA) { resolveRewindPlaylistNotification(context, playlist) }
        lifecycle.withStarted {
            if (id != null && owner != null && ProfileWorkOwner.isBound(context, owner)) {
                navController.navigate("${NavRoutes.localPlaylist.name}/$id")
            }
            onPlaylistDelivered()
        }
    }
}

@Composable
internal fun DeliverOpenPlayerFromNotification(
    pending: Boolean,
    delivery: Long,
    navigationReady: Boolean,
    coroutineScope: CoroutineScope,
    playerSheetState: PlayerSheetState,
    canDeliverNow: () -> Boolean,
    onConsumed: () -> Unit,
    onPresent: () -> Unit,
) {
    LaunchedEffect(pending, delivery, navigationReady) {
        if (!canDeliverNow()) return@LaunchedEffect

        onConsumed()
        if (playerSheetState.value < playerSheetState.expandedBound) {
            // The composition scope keeps the delayed expansion alive when clearing pending restarts the effect.
            coroutineScope.presentMiniplayerThenExpand(playerSheetState, onPresent = onPresent)
        }
    }
}

@Composable
internal fun DeliverSettingsShortcut(
    lifecycle: Lifecycle,
    navController: NavController,
    route: NavRoutes,
    pending: Boolean,
    delivery: Long,
    navigationReady: Boolean,
    onDelivered: () -> Unit,
) {
    DeliverRouteWhenReady(lifecycle, navController, route.name.takeIf { pending }, delivery, navigationReady, onDelivered,
        singleTop = route == NavRoutes.updater,
    )
}

@Composable
private fun DeliverRouteWhenReady(
    lifecycle: Lifecycle,
    navController: NavController,
    route: String?,
    delivery: Long,
    navigationReady: Boolean,
    onDelivered: () -> Unit,
    singleTop: Boolean = false,
    canDeliver: suspend () -> Boolean = { true },
) {
    LaunchedEffect(route, delivery, navigationReady) {
        if (!navigationReady || route == null) return@LaunchedEffect
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
        navController.currentBackStackEntryFlow.first()
        val allowed = canDeliver()
        lifecycle.withStarted {
            if (allowed) navController.navigate(route) { launchSingleTop = singleTop }
            onDelivered()
        }
    }
}

@Composable
internal fun DrainDeferredLibraryIntents(
    lifecycle: Lifecycle,
    navController: NavController,
    navigationReady: Boolean,
    queue: DeferredLibraryIntents,
    awaitRestoredNavigation: suspend () -> Unit,
    consumersIdle: () -> Boolean,
    dispatch: (Intent) -> Unit,
) {
    LaunchedEffect(navigationReady, navController) {
        if (!navigationReady) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            navController.currentBackStackEntryFlow.first()
            awaitRestoredNavigation()
            while (true) {
                queue.drain(consumersIdle, dispatch)
                snapshotFlow { queue.hasQueued }.first { it }
            }
        }
    }
}

@Composable
internal fun DeliverLibraryUri(
    lifecycle: Lifecycle,
    navController: NavController,
    uri: Uri?,
    delivery: Long,
    navigationReady: Boolean,
    isStillPending: (Uri, Long) -> Boolean,
    open: suspend (Uri) -> Unit,
    onDelivered: () -> Unit,
) {
    LaunchedEffect(uri, delivery, navigationReady) {
        if (!navigationReady || uri == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!isStillPending(uri, delivery)) return@repeatOnLifecycle
            navController.currentBackStackEntryFlow.first()
            if (!isStillPending(uri, delivery)) return@repeatOnLifecycle
            try {
                open(uri)
            } catch (cancelled: CancellationException) {
                // A restarted activity must still be able to deliver the pending URI.
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("MainActivity").e(error, "Could not handle a library link")
            }
            if (isStillPending(uri, delivery)) onDelivered()
        }
    }
}
