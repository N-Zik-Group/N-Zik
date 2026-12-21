package app.n_zik.android.app.navigation.graph

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController

import app.n_zik.android.app.navigation.chrome.chromeComposable
import app.n_zik.android.feature.easter.screen.EasterScreen
import app.n_zik.android.feature.home.screen.header.LocalHomeGlassInAppHeader
import app.n_zik.android.feature.home.screen.header.LocalHomeToolbarRouteProgress
import app.n_zik.android.feature.home.screen.header.homeToolbarProgress
import app.n_zik.android.feature.home.screen.HomeScreen
import app.n_zik.android.feature.easter.content.EasterEgg
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.feature.player.screen.queue.Queue

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(
    ExperimentalAnimationApi::class,
    ExperimentalFoundationApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalComposeUiApi::class,
    ExperimentalTextApi::class,
)
@UnstableApi
internal fun NavGraphBuilder.appNavigationGraph(
    navController: NavHostController,
    context: Context,
    miniPlayer: @Composable () -> Unit,
    transitionEffect: () -> TransitionEffect,
    pendingShortcutTab: () -> Int,
    pendingShortcutDelivery: () -> Long,
    acknowledgeShortcut: () -> (Long) -> Unit,
    modalBottomSheetPage: @Composable (content: @Composable () -> Unit) -> Unit,
) {
    val navigateToPlaylist =
        { browseId: String -> navController.navigateClean(onlinePlaylistRoute(browseId), context) }

    chromeComposable(route = NavRoutes.home.name) {
        val toolbarProgress = if (LocalHomeGlassInAppHeader.current && transitionEffect() != TransitionEffect.None) {
            homeToolbarProgress()
        } else null
        CompositionLocalProvider(LocalHomeToolbarRouteProgress provides toolbarProgress) {
            HomeScreen(
                navController = navController,
                onPlaylistUrl = navigateToPlaylist,
                miniPlayer = miniPlayer,
                openTabFromShortcut = pendingShortcutTab(),
                shortcutDelivery = pendingShortcutDelivery(),
                onShortcutConsumed = acknowledgeShortcut(),
            )
        }
    }

    chromeComposable(route = NavRoutes.easterOne.name) {
        EasterScreen(navController = navController, egg = EasterEgg.PACMAN)
    }

    chromeComposable(route = NavRoutes.easterTwo.name) {
        EasterScreen(navController = navController, egg = EasterEgg.SNAKE)
    }

    chromeComposable(route = NavRoutes.queue.name) {
        modalBottomSheetPage {
            Queue(
                navController = navController,
                onDismiss = {},
                onDiscoverClick = {}
            )
        }
    }

    libraryDetailDestinations(navController, miniPlayer)

    appScreenDestinations(navController, miniPlayer)
}
