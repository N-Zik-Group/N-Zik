package app.n_zik.android.app.navigation.chrome

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.app.navigation.rail.sideNavigationOwnsHeader
import app.n_zik.android.design.helpers.ui.LandscapeBars
import app.n_zik.android.design.helpers.ui.hidesBarsInLandscape
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.app.navigation.policy.currentPageNavigationEntry
import app.n_zik.android.integration.discord.settings.DiscordUiState
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Keeps outgoing page geometry tied to its own entry during navigation transitions. */
@Composable
internal fun hidePageBarsInLandscapeMobile(): Boolean {
    if (sideNavigationOwnsHeader(NavigationBarPosition.current())) return false
    val configuration = LocalConfiguration.current
    val entry = currentPageNavigationEntry()
    val route = if (entry != null) entry.destination.route else {
        val currentRoute by DiscordUiState.currentRoute.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
        currentRoute
    }
    val homeTab by DiscordUiState.currentHomeTab.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    return hidesBarsInLandscape(
        isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
        smallestScreenWidthDp = configuration.smallestScreenWidthDp,
        route = route,
        homeTab = homeTab,
    ) && !LandscapeBars.revealed
}
