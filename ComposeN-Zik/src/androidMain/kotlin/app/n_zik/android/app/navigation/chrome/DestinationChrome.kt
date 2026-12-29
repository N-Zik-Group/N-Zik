package app.n_zik.android.app.navigation.chrome

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.n_zik.android.app.navigation.header.LocalAppHeaderContentInset
import app.n_zik.android.app.navigation.header.LocalAppHeaderOverlayInset
import app.n_zik.android.app.navigation.header.appHeaderViewport
import app.n_zik.android.app.navigation.rail.LocalSideRailContentInsets
import app.n_zik.android.app.navigation.rail.sideNavigationOwnsHeader
import app.n_zik.android.app.navigation.rail.sidePageOwnsTopInset
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.design.glass.policy.LocalGlassScope
import app.n_zik.android.design.glass.policy.glassScopeForRoute
import app.n_zik.android.app.navigation.policy.LocalPageNavigationEntry
import app.n_zik.android.data.settings.playerPositionKey
import app.n_zik.android.data.settings.rememberPreference

/** Each animated destination retains its own inset policy until it leaves composition. */
internal fun NavGraphBuilder.chromeComposable(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    deepLinks: List<NavDeepLink> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    composable(route = route, arguments = arguments, deepLinks = deepLinks) { entry ->
        // The owner's locals can already point at the incoming entry during the exit animation.
        CompositionLocalProvider(LocalPageNavigationEntry provides entry) {
            DestinationChrome(entry.destination.route) { content(entry) }
        }
    }
}

/** Reads live geometry but selects ownership from the rendered entry, never the navigation target. */
@Composable
internal fun DestinationChrome(route: String?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGlassScope provides glassScopeForRoute(route)) {
        DestinationChromeInsets(route, content)
    }
}

@Composable
private fun DestinationChromeInsets(route: String?, content: @Composable () -> Unit) {
    // The Rewind deck owns its safe areas and must remain full screen during header motion.
    val destination = route?.substringBefore('?')
    if (destination == "rewind") {
        Box(Modifier.fillMaxSize()) { content() }
        return
    }
    val position = NavigationBarPosition.current()
    val ownsInsets = pageOwnsChromeInsets(route)
    val hasSideHeader = sideNavigationOwnsHeader(position)
    val ownsTopInset = ownsInsets || (hasSideHeader && sidePageOwnsTopInset(route))
    val headerInset = LocalAppHeaderContentInset.current
    val headerOverlayInset = LocalAppHeaderOverlayInset.current
    val inheritedPlayerInsets = LocalPlayerAwareWindowInsets.current
    val playerInsets = destinationPlayerInsets(destination, inheritedPlayerInsets)
    val density = LocalDensity.current
    val (left, right) = railPadding(position, hasSideHeader)
    val railInsets = if (ownsInsets) WindowInsets(left = left, right = right) else WindowInsets(0, 0, 0, 0)

    CompositionLocalProvider(
        LocalSideRailContentInsets provides railInsets,
        LocalPlayerAwareWindowInsets provides playerInsets.add(railInsets),
        LocalAppHeaderContentInset provides { if (ownsTopInset) headerInset() else 0.dp },
        LocalAppHeaderOverlayInset provides { if (ownsInsets) headerOverlayInset() else 0.dp },
    ) {
        Box(
            Modifier.fillMaxSize()
                .destinationRailPadding(ownsInsets, left, right)
                .then(if (ownsTopInset) Modifier else Modifier.appHeaderViewport {
                    with(density) { headerInset().roundToPx() }
                })
        ) { content() }
    }
}

private fun Modifier.destinationRailPadding(ownsInsets: Boolean, left: Dp, right: Dp): Modifier =
    if (ownsInsets) absolutePadding(left = 0.dp, right = 0.dp) else absolutePadding(left = left, right = right)

@Composable
private fun railPadding(position: NavigationBarPosition, hasSideHeader: Boolean): Pair<Dp, Dp> {
    val left = if (hasSideHeader && position == NavigationBarPosition.Left) Dimensions.navigationRailWidth else 0.dp
    val right = if (hasSideHeader && position == NavigationBarPosition.Right) Dimensions.navigationRailWidth else 0.dp
    return left to right
}

@Composable
private fun destinationPlayerInsets(destination: String?, inheritedPlayerInsets: WindowInsets): WindowInsets {
    val topSettingsPlayer = if (destination == NavRoutes.settings.name) {
        val position by rememberPreference(playerPositionKey, PlayerPosition.Bottom)
        position == PlayerPosition.Top
    } else false
    // Neither a hidden updater player nor a top-anchored settings player occupies the bottom edge.
    return if (destination == NavRoutes.updater.name || topSettingsPlayer) {
        inheritedPlayerInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
            .add(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom))
    } else inheritedPlayerInsets
}
