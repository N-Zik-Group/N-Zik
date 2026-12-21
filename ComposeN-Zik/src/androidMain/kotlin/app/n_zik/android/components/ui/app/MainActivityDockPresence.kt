package app.n_zik.android.components.ui.app

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry

import app.n_zik.android.components.dialog.settings.home.HomeTabsSettingsDialog
import app.n_zik.android.components.navigation.dock.FloatingDockEnvironment
import app.n_zik.android.components.ui.screens.home.screen.activeHomeTabIds
import app.n_zik.android.enums.navigation.NavRoutes
import app.n_zik.android.utils.ui.appNavBarPresentForRoute
import app.n_zik.android.core.settings.enableQuickPicksPageKey
import app.n_zik.android.core.settings.homeTabsOrderKey
import app.n_zik.android.core.settings.rememberPreference

internal data class MainActivityDockPresence(
    val hasNavBar: Boolean,
    val pageDock: FloatingDockEnvironment,
    val dockPresence: State<Float>,
)

@Composable
internal fun rememberMainActivityDockPresence(
    playerEntry: NavBackStackEntry?,
    playerRoute: String?,
    areBarsHidden: Boolean,
    floatingDock: FloatingDockEnvironment,
): MainActivityDockPresence {
    // Match HomeScreen so settings changes update the mini-player as tabs cross the two-button threshold.
    val quickPicksTabEnabled by rememberPreference(enableQuickPicksPageKey, true)
    val songsTabEnabled by rememberPreference("hometab_songs_enabled", true)
    val artistsTabEnabled by rememberPreference("hometab_artists_enabled", true)
    val albumsTabEnabled by rememberPreference("hometab_albums_enabled", true)
    val playlistsTabEnabled by rememberPreference("hometab_playlists_enabled", true)
    val homeTabsOrderSerialized by rememberPreference(homeTabsOrderKey, "")
    val activeHomeTabCount = remember(homeTabsOrderSerialized, quickPicksTabEnabled, songsTabEnabled, artistsTabEnabled, albumsTabEnabled, playlistsTabEnabled) {
        activeHomeTabIds(
            HomeTabsSettingsDialog.parseOrder(homeTabsOrderSerialized),
            quickPicksTabEnabled,
            songsTabEnabled,
            artistsTabEnabled,
            albumsTabEnabled,
            playlistsTabEnabled,
        ).size
    }
    val hasNavBar = !areBarsHidden &&
        (floatingDock.state.registeredPresence(floatingDock.pageKey)
            ?: appNavBarPresentForRoute(
                playerRoute,
                activeHomeTabCount,
                destinationId = if (playerRoute == "${NavRoutes.artist.name}/{id}") {
                    playerEntry?.arguments?.getString("id")
                } else null,
            ))
    val pageDock = floatingDock.copy(pagePresence = hasNavBar)
    val dockPresence = animateFloatAsState(
        targetValue = if (hasNavBar) 1f else 0f,
        animationSpec = tween(320, easing = CubicBezierEasing(.2f, 0f, 0f, 1f)),
        label = "miniDockPresence",
    )
    return MainActivityDockPresence(hasNavBar, pageDock, dockPresence)
}
