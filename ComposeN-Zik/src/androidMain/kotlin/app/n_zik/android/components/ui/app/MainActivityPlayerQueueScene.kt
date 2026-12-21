package app.n_zik.android.components.ui.app

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavHostController
import kotlinx.coroutines.CoroutineScope

import app.n_zik.android.MainActivity
import app.n_zik.android.components.navigation.graph.AppNavigation
import app.n_zik.android.components.navigation.dock.FloatingDockEnvironment
import app.n_zik.android.components.onboarding.OnboardingFlow
import app.n_zik.android.components.player.miniplayer.MiniPlayerQueueOverlay
import app.n_zik.android.components.player.miniplayer.MiniPlayerQueueScene
import app.n_zik.android.components.player.layout.PlayerCoveredPage
import app.n_zik.android.enums.navigation.NavRoutes
import app.n_zik.android.enums.navigation.NavigationBarPosition
import app.n_zik.android.ui.screens.player.scene.PlayerSheetState

@Composable
@RequiresApi(Build.VERSION_CODES.O)
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(
    ExperimentalAnimationApi::class,
    ExperimentalFoundationApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalTextApi::class,
)
internal fun MainActivity.MainActivityPlayerQueueScene(
    miniQueueVisible: Boolean,
    showQueueOverlay: () -> Boolean,
    onClearQueueOverlay: () -> Unit,
    onQueueVisibilityChanged: (Boolean) -> Unit,
    sheetPlayer: Player?,
    currentMediaId: String?,
    playerSheetState: PlayerSheetState,
    currentRoute: String?,
    playerLayout: MainActivityPlayerLayout,
    floatingDock: FloatingDockEnvironment,
    topDock: Boolean,
    isTopPlayer: Boolean,
    isLandscape: Boolean,
    bottomDp: Dp,
    navBarBottomPad: Dp,
    dockPresence: State<Float>,
    density: Density,
    bottomNavigationImeLift: () -> Int,
    playerTopPadding: (() -> Dp)?,
    playerPlacementKey: Any?,
    bottomBarOffsetState: State<Float>,
    navController: NavHostController,
    coroutineScope: CoroutineScope,
    hasNavBar: Boolean,
    hasSideNavBarVisible: Boolean,
    openTabFromShortcut: Int,
) {
    MiniPlayerQueueScene(
        queueVisible = miniQueueVisible,
        scene = {
            OnboardingFlow(onboardingStep, onAdvance = ::advanceOnboarding) {
                PlayerCoveredPage(
                    covered = playerSheetState.isExpanded,
                    reduceGlassEffects = playerSheetState.isAboveCollapsed,
                ) {
                    AppNavigation(
                        navController = navController,
                        miniPlayer = {},
                        hasTopNavBarVisible = NavigationBarPosition.Top.isCurrent() && hasNavBar,
                        hasSideNavBarVisible = hasSideNavBarVisible,
                        hasPageNavBar = hasNavBar,
                        openTabFromShortcut = openTabFromShortcut.takeIf {
                            currentRoute?.startsWith(NavRoutes.home.name) == true
                        } ?: -1,
                        shortcutDelivery = libraryIntentDelivery,
                        onShortcutConsumed = { delivery ->
                            if (libraryIntentDelivery == delivery) shortcutIntentAction = null
                        },
                    )
                }
            }

            MainActivityPlayerSheet(
                sheetPlayer = sheetPlayer,
                currentMediaId = currentMediaId,
                playerSheetState = playerSheetState,
                currentRoute = currentRoute,
                playerLayout = playerLayout,
                floatingDock = floatingDock,
                topDock = topDock,
                isTopPlayer = isTopPlayer,
                isLandscape = isLandscape,
                bottomDp = bottomDp,
                navBarBottomPad = navBarBottomPad,
                dockPresence = dockPresence,
                density = density,
                bottomNavigationImeLift = bottomNavigationImeLift,
                playerTopPadding = playerTopPadding,
                playerPlacementKey = playerPlacementKey,
                bottomBarOffsetState = bottomBarOffsetState,
                navController = navController,
                coroutineScope = coroutineScope,
                onClearQueueOverlay = onClearQueueOverlay,
            )
        },
        overlay = {
            MiniPlayerQueueOverlay(
                showSheet = showQueueOverlay(),
                navController = navController,
                onDismiss = onClearQueueOverlay,
                onShowPlayer = { playerSheetState.expandSoft() },
                onVisibilityChange = onQueueVisibilityChanged,
            )
        },
    )
}
