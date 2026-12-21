package app.n_zik.android.components.navigation.graph

import app.n_zik.android.utils.ui.LANDSCAPE_BARS_ANIMATION_MS
import app.n_zik.android.utils.ui.hideBarsInLandscapeMobile
import app.n_zik.android.utils.ui.isLandscapeBarlessScreen
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.graphicsLayer
import android.content.res.Configuration
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.core.spring

import app.n_zik.android.components.navigation.header.AppHeaderOverlay
import app.n_zik.android.components.navigation.header.LocalAppHeaderContentInset
import app.n_zik.android.components.navigation.header.LocalAppHeaderInitialContentInset
import app.n_zik.android.components.navigation.header.LocalAppHeaderOverlayInset
import app.n_zik.android.components.navigation.header.appHeaderContentInsetPx
import app.n_zik.android.components.navigation.header.appHeaderOverlayTopPx
import app.n_zik.android.components.navigation.header.navigationStatusColor
import app.n_zik.android.components.navigation.header.topNavigationStatusFill
import app.n_zik.android.components.navigation.rail.LocalSideRail
import app.n_zik.android.components.navigation.rail.PersistentSideHeader
import app.n_zik.android.components.navigation.rail.SideRailState
import app.n_zik.android.components.glass.policy.LocalGlassScope
import app.n_zik.android.components.glass.policy.glassScopeForRoute
import app.n_zik.android.components.settings.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.ui.screens.home.header.HomeTopContentCover
import app.n_zik.android.ui.styling.navigationSurfaceColor
import app.n_zik.android.LocalBottomBarOffset
import app.n_zik.android.components.navigation.dock.LocalFloatingDock
import app.n_zik.android.components.navigation.dock.PersistentHorizontalNavigation
import app.n_zik.android.components.player.miniplayer.APP_HEADER_HEIGHT
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.components.glass.policy.GlassRenderer
import app.n_zik.android.components.glass.policy.glassRenderer
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.glass.artwork.PublishGlassArtworkTint
import app.n_zik.android.components.glass.overlay.GlassMenuHostState
import app.n_zik.android.components.glass.overlay.GlassOverlayHost
import app.n_zik.android.components.glass.dialog.GlassDialogOverlayHost
import app.n_zik.android.components.glass.dialog.GlassModalContent
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.material.GlassNavigationContent
import app.n_zik.android.enums.player.PlayerPosition
import app.n_zik.android.core.settings.playerPositionKey
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.core.navigation.ScreenTransitions
import app.n_zik.android.core.navigation.LocalSettingsBackNavigation
import app.n_zik.android.core.navigation.SettingsBackNavigation
import app.n_zik.android.components.search.SearchResultsViewport
import app.n_zik.android.components.theme.appearanceBackground
import app.n_zik.android.components.navigation.header.AppHeader
import app.n_zik.android.components.navigation.header.LocalHeaderProfileFace
import app.n_zik.android.components.navigation.header.rememberHeaderProfileFace
import app.n_zik.android.components.navigation.header.LocalSideHeaderMenuTrigger
import app.n_zik.android.components.glass.menu.GlassMenuTriggerState
import app.n_zik.android.components.navigation.header.LocalSideHeaderSearchProgress
import app.n_zik.android.components.navigation.header.headerSearchJoinProgress
import app.n_zik.android.core.navigation.currentSearchShortcutRoute
import app.n_zik.android.core.navigation.shouldShowSearchShortcut
import app.n_zik.android.enums.navigation.NavRoutes
import app.n_zik.android.enums.navigation.NavigationBarPosition
import app.n_zik.android.enums.appearance.TransitionEffect
import app.n_zik.android.core.ondevice.isDeviceArtistId
import app.n_zik.android.extensions.discord.settings.DiscordUiState
import app.n_zik.android.components.ui.screens.home.header.LocalDrawHomeGlassPane
import app.n_zik.android.components.ui.screens.home.header.LocalHomeGlassInAppHeader
import app.n_zik.android.components.ui.screens.home.header.LocalHomeLandscapeTopCover
import app.n_zik.android.components.ui.screens.home.header.LocalHomeTopCover
import app.n_zik.android.components.navigation.header.LocalUnifiedTopGlassSurface
import app.n_zik.android.components.ui.screens.home.header.LocalHomeTopDockFoldProgress
import app.n_zik.android.components.ui.screens.home.header.LocalHomeTopMiniPlayerAnchor
import app.n_zik.android.core.settings.clearPreference
import app.n_zik.android.core.settings.homeScreenTabIndexKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.transitionEffectKey
import app.n_zik.android.core.settings.disableNavigationBackStackKey
import app.n_zik.android.LocalTopBarOffset
import app.n_zik.android.components.ui.screens.home.header.LocalSharedHomeHeaderGlass
import app.n_zik.android.components.ui.screens.home.header.rememberSharedHomeHeaderGlass
import app.n_zik.android.components.ui.screens.home.header.usesSharedHomeHeaderGlass

fun NavHostController.navigateClean(route: String, context: Context) {
    val disableBackStack = context.preferences.getBoolean(disableNavigationBackStackKey, false)
    if (disableBackStack) {
        navigate(route) {
            popUpTo(NavRoutes.home.name) { saveState = false }
            launchSingleTop = true
        }
    } else {
        navigate(route)
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@androidx.annotation.OptIn()
@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalAnimationApi::class,
    ExperimentalTextApi::class,
    ExperimentalComposeUiApi::class,
    ExperimentalMaterial3Api::class,
)
@UnstableApi
@Composable
fun AppNavigation(
    navController: NavHostController,
    miniPlayer: @Composable () -> Unit = {},
    openTabFromShortcut: Int,
    shortcutDelivery: Long = 0L,
    onShortcutConsumed: (Long) -> Unit = {},
    hasTopNavBarVisible: Boolean = false,
    hasSideNavBarVisible: Boolean = false,
    hasPageNavBar: Boolean = false,
) {
    val preview = LocalThemePreview.current
    val pendingShortcutTab by rememberUpdatedState(openTabFromShortcut)
    val pendingShortcutDelivery by rememberUpdatedState(shortcutDelivery)
    val acknowledgeShortcut by rememberUpdatedState(onShortcutConsumed)
    val sideRail = remember(navController) { SideRailState() }
    val headerProfileFace = rememberHeaderProfileFace()
    val sideHeaderMenuTrigger = remember(navController) { GlassMenuTriggerState() }
    val navigationPosition = NavigationBarPosition.current()
    val horizontalDock = LocalFloatingDock.current
    val horizontalBottomOffset = LocalBottomBarOffset.current
    val sideHeaderSearchProgress = headerSearchJoinProgress(
        shouldShowSearchShortcut(currentSearchShortcutRoute(navController))
    )
    val glassSettings = rememberGlassSettings()
    val parentGlassHost = LocalGlassMenuHost.current
    val glassMenuHost = parentGlassHost ?: remember { GlassMenuHostState() }
    val pageBackdrop = rememberLayerBackdrop()
    val overlayBackdrop = rememberLayerBackdrop()
    val unifiedTopBackdrop = rememberLayerBackdrop()
    val currentEntry by navController.currentBackStackEntryAsState()
    val route = currentEntry?.destination?.route
    val captureGlass = glassSettings.enabled && glassRenderer(glassSettings) != GlassRenderer.Tint
    val playerPosition by rememberPreference(playerPositionKey, PlayerPosition.Bottom)
    // The bottom dock and mini-player can both sample the page directly. Recording
    // the dock in a second full-screen source also records its optical panes again
    // on every fold frame.
    val captureMiniChrome = captureGlass && playerPosition == PlayerPosition.Top &&
        glassSettings.usesGlassMaterial(GlassArea.MiniPlayer)
    val captureNavigationOverlay = captureGlass && parentGlassHost?.sceneBackdrop == null
    SideEffect {
        glassMenuHost.backdrop = if (captureGlass) pageBackdrop else null
        glassMenuHost.overlayBackdrop = if (captureNavigationOverlay) overlayBackdrop else null
    }
    DisposableEffect(glassMenuHost, pageBackdrop, overlayBackdrop) {
        onDispose {
            if (glassMenuHost.backdrop === pageBackdrop) glassMenuHost.backdrop = null
            if (glassMenuHost.overlayBackdrop === overlayBackdrop) glassMenuHost.overlayBackdrop = null
        }
    }
    val binder = LocalPlayerServiceBinder.current
    val playerGeneration by binder?.playerUpdateTrigger?.collectAsStateWithLifecycle(0)
        ?: remember { mutableStateOf(0) }
    // Crossfade replaces the player facade without replacing the service binder.
    val player = remember(binder, playerGeneration, preview) { preview?.player ?: binder?.player }
    PublishGlassArtworkTint(glassMenuHost, player, glassSettings.enabled || glassMenuHost.standaloneSettings)
    val transitionEffect by rememberPreference(transitionEffectKey, TransitionEffect.Fade)

    @Composable
    fun modalBottomSheetPage(content: @Composable () -> Unit) {
        NavigationSheetDestination(
            onDismiss = {
                if (navController.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED)
                    navController.popBackStack()
            },
            content = content,
        )
    }

    // Clearing homeScreenTabIndex in opening app.
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        if (preview == null) clearPreference(context, homeScreenTabIndexKey)
    }

    val transitions = remember(transitionEffect) { ScreenTransitions(transitionEffect) }

    val disableBackStack by rememberPreference(disableNavigationBackStackKey, false)
    val expectsDestinationTabs = hasPageNavBar && currentEntry?.let { entry ->
        !entry.destination.route.orEmpty().startsWith("${NavRoutes.artist.name}/") ||
            !isDeviceArtistId(entry.arguments?.getString("id").orEmpty())
    } != false
    val settingsBackNavigation = remember(navController) {
        SettingsBackNavigation { currentEntry?.destination?.route }
    }
    val isHome = currentEntry?.destination?.route?.startsWith(NavRoutes.home.name) ?: true
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val currentHomeTab by if (preview == null) DiscordUiState.currentHomeTab.collectAsStateWithLifecycle()
        else preview.homeTab
    val isQuickPicks = isHome && (currentHomeTab == null || currentHomeTab == "quickpicks")
    val useSharedHomeGlass = usesSharedHomeHeaderGlass(isHome, currentHomeTab, navigationPosition, glassSettings)
    val bannerMaterial = glassSettings.usesGlassMaterial(GlassArea.TopBar)
    val keepHeaderSurface = navigationPosition.isHorizontal && bannerMaterial
    val sharedHomeGlass = rememberSharedHomeHeaderGlass(
        enabled = useSharedHomeGlass,
        pageKey = NavRoutes.home.name,
        topNavigation = navigationPosition == NavigationBarPosition.Top,
        keepHeaderSurface = keepHeaderSurface,
    )
    val drawSharedHeader = sharedHomeGlass != null && keepHeaderSurface
    val isRewind = currentEntry?.destination?.route?.let { route ->
        route == NavRoutes.rewind.name || route.startsWith("${NavRoutes.rewind.name}?")
    } ?: false

    val interceptBackToHome = disableBackStack && !isHome && !settingsBackNavigation.hasNestedBackStack
    AppBackToHomeEffect(navController, settingsBackNavigation, currentEntry, interceptBackToHome)

    // Phone in landscape on the Songs/Album/Artist/Library tabs: the app header is hidden until
    // the toggle button slides it in (and it slides out again on the next tap or scroll)
    val isBarlessScreen = isLandscapeBarlessScreen() && !hasSideNavBarVisible
    val hideTopBar = hideBarsInLandscapeMobile() && !hasSideNavBarVisible
    // Kept as State objects and only read while laying out: the slide moves the content every
    // frame, and reading it here in composition would recompose the whole nav graph each frame
    val headerProgress = animateFloatAsState(
        targetValue = if (hideTopBar) 0f else 1f,
        animationSpec = tween(LANDSCAPE_BARS_ANIMATION_MS, easing = FastOutSlowInEasing),
        label = "landscapeHeaderProgress"
    )
    // Rewind is a full-screen deck: the header slides up out of the screen on a jelly spring
    // (and slides back in with the same bounce when leaving the deck)
    val rewindHeaderProgress = animateFloatAsState(
        targetValue = if (isRewind) 0f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "rewindHeaderProgress"
    )
    val isBarlessScreenState = rememberUpdatedState(isBarlessScreen)
    // Home chrome uses the same scroll offset in landscape as in portrait. The
    // landscape toggle still controls the navigation tabs, not a second header clock.
    val toggleDrivesHeader = remember {
        derivedStateOf { isBarlessScreenState.value }
    }

    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.safeDrawing.getTop(density)
    val statusBarLeftPx = WindowInsets.safeDrawing.getLeft(density, androidx.compose.ui.unit.LayoutDirection.Ltr)
    val statusBarRightPx = WindowInsets.safeDrawing.getRight(density, androidx.compose.ui.unit.LayoutDirection.Ltr)
    val headerRowHeightPx = with(density) { (if (hasSideNavBarVisible) 0.dp else APP_HEADER_HEIGHT).toPx() }
    val headerHeightPx = with(density) { (if (hasSideNavBarVisible) 0.dp else APP_HEADER_HEIGHT).roundToPx() } + statusBarTopPx
    val navBaseColor = navigationSurfaceColor()
    val homeTopMiniAnchor = LocalHomeTopMiniPlayerAnchor.current
    val scrollTopBarOffset = LocalTopBarOffset.current
    val topBarOffsetState = remember(headerHeightPx, scrollTopBarOffset, hasSideNavBarVisible) {
        derivedStateOf {
            if (hasSideNavBarVisible) 0f
            else if (toggleDrivesHeader.value) -(1f - headerProgress.value) * headerHeightPx
            // Rewind slide is additive: 0 on every normal screen, -headerHeight on the deck
            else scrollTopBarOffset.value - (1f - rewindHeaderProgress.value) * headerHeightPx
        }
    }

    CompositionLocalProvider(
        LocalSideRail provides sideRail,
        LocalHeaderProfileFace provides headerProfileFace,
        LocalSideHeaderMenuTrigger provides sideHeaderMenuTrigger,
        LocalSideHeaderSearchProgress provides sideHeaderSearchProgress,
        LocalSettingsBackNavigation provides settingsBackNavigation,
        LocalSharedHomeHeaderGlass provides sharedHomeGlass,
        LocalDrawHomeGlassPane provides useSharedHomeGlass,
        LocalHomeGlassInAppHeader provides drawSharedHeader,
        LocalUnifiedTopGlassSurface provides unifiedTopBackdrop.takeIf {
            hasTopNavBarVisible && glassSettings.usesGlassMaterial(GlassArea.Nav)
        },
        LocalGlassMenuHost provides glassMenuHost,
        LocalHomeTopCover provides (isBarlessScreen || hasSideNavBarVisible),
        LocalHomeLandscapeTopCover provides isBarlessScreen,
        LocalHomeTopDockFoldProgress provides {
            if (hasTopNavBarVisible) horizontalDock?.navigationProgress ?: 0f else 0f
        },
        LocalAppHeaderInitialContentInset provides {
            with(density) {
                appHeaderContentInsetPx(
                    headerRowHeightPx, statusBarTopPx.toFloat(), isBarlessScreen, 0f,
                ).toDp()
            }
        },
        LocalAppHeaderContentInset provides {
            with(density) {
                appHeaderContentInsetPx(
                    headerRowHeightPx, statusBarTopPx.toFloat(), isBarlessScreen, headerProgress.value,
                ).toDp()
            }
        },
        LocalAppHeaderOverlayInset provides {
            with(density) {
                appHeaderOverlayTopPx(headerRowHeightPx, statusBarTopPx.toFloat(), topBarOffsetState.value).toDp()
            }
        },
    ) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    GlassModalContent(glassMenuHost, manageFocus = parentGlassHost == null, focusSessionKey = currentEntry?.id) {
    GlassNavigationContent(glassMenuHost, enabled = captureMiniChrome, modifier = Modifier.appearanceBackground()) {
    AppHeaderOverlay(
        // The page-only capture cannot cover the header: a fully expanded menu would
        // sample transparent pixels over the header and expose its unblurred icons.
        // Keep this outer capture separate so header glass still samples pageBackdrop.
        // The transparent header also needs the root appearance background inside
        // the capture, or its gaps expose an abrupt optical boundary above the page.
        modifier = Modifier.fillMaxSize()
            .then(if (captureNavigationOverlay) Modifier.layerBackdrop(
                overlayBackdrop,
                frozen = { !glassMenuHost.hasOverlays },
            ).appearanceBackground() else Modifier)
            .topNavigationStatusFill(
                visible = hasTopNavBarVisible && !glassSettings.usesGlassMaterial(GlassArea.Nav),
                statusBarTopPx = statusBarTopPx.toFloat(),
                horizontalStartInsetPx = statusBarLeftPx.toFloat(),
                horizontalEndInsetPx = statusBarRightPx.toFloat(),
                headerHeightPx = headerRowHeightPx,
                color = navBaseColor,
                headerColor = if (hasSideNavBarVisible || bannerMaterial ||
                    (isHome && isLandscape)) null
                    else if (hasTopNavBarVisible) navBaseColor else colorPalette().background0,
                headerOffsetPx = { topBarOffsetState.value },
            ),
        headerClipBottomPx = if (hasTopNavBarVisible) {
            { appHeaderOverlayTopPx(headerRowHeightPx, statusBarTopPx.toFloat(), topBarOffsetState.value).toInt() }
        } else null,
        navigation = {
    if (navigationPosition.isHorizontal || navigationPosition.isFloating) CompositionLocalProvider(
        LocalGlassBackdrop provides pageBackdrop.takeIf { captureGlass },
    ) {
        PersistentHorizontalNavigation(
            position = navigationPosition,
            pageKey = { currentEntry?.id },
            expectsTabs = { expectsDestinationTabs },
            registration = { horizontalDock?.state?.registration(it) },
            hidden = hideTopBar,
            topPx = { appHeaderOverlayTopPx(headerRowHeightPx, statusBarTopPx.toFloat(), topBarOffsetState.value).toInt() },
            bottomOffsetPx = { horizontalBottomOffset.value },
        )
    }
        },
        // Expanded Top chrome covers the fixed mini-player gap. The compact dock
        // keeps its own surface and lets page content show around the capsule.
        topContentCover = {
            HomeTopContentCover(
                sharedHomeGlass = sharedHomeGlass.takeIf { drawSharedHeader },
                glassSettings = glassSettings,
                pageBackdrop = pageBackdrop,
                headerRowHeightPx = headerRowHeightPx,
                statusBarTopPx = statusBarTopPx.toFloat(),
                topBarOffsetState = topBarOffsetState,
                homeTopMiniAnchor = homeTopMiniAnchor,
                showCompactCover = isHome && !isQuickPicks && hasTopNavBarVisible,
                navigationProgress = { horizontalDock?.navigationProgress ?: 0f },
            )
        },
        // Side rails own the controls; horizontal headers keep their layout-only scroll motion.
        header = {
            if (!hasSideNavBarVisible) CompositionLocalProvider(
                LocalTopBarOffset provides topBarOffsetState,
                LocalGlassBackdrop provides pageBackdrop.takeIf { captureGlass },
            ) {
                AppHeader(navController).Draw(
                    backgroundOverride = if (hasTopNavBarVisible) navigationStatusColor(glassSettings) else null,
                    statusBackgroundVisible = hasTopNavBarVisible,
                )
            }
        },
    ) {
    SearchResultsViewport {
    CompositionLocalProvider(
        LocalGlassScope provides
            glassScopeForRoute(currentEntry?.destination?.route),
    ) {
    NavHost(
        modifier = Modifier.fillMaxSize()
            .then(if (captureGlass) Modifier.graphicsLayer().layerBackdrop(pageBackdrop) else Modifier),
        navController = navController,
        startDestination = NavRoutes.home.name,
        enterTransition = transitions.enterTransition,
        exitTransition = transitions.exitTransition,
        popEnterTransition = transitions.popEnterTransition,
        popExitTransition = transitions.popExitTransition,
        predictivePopEnterTransition = transitions.predictivePopEnterTransition,
        predictivePopExitTransition = transitions.predictivePopExitTransition,
    ) {
        appNavigationGraph(
            navController = navController,
            context = context,
            miniPlayer = miniPlayer,
            transitionEffect = { transitionEffect },
            pendingShortcutTab = { pendingShortcutTab },
            pendingShortcutDelivery = { pendingShortcutDelivery },
            acknowledgeShortcut = { acknowledgeShortcut },
            modalBottomSheetPage = { content -> modalBottomSheetPage(content) },
        )
    }
    } // end destination Glass scope
    } // end SearchResultsViewport
    }
    if (!navigationPosition.isHorizontal && !navigationPosition.isFloating) CompositionLocalProvider(
        LocalGlassBackdrop provides pageBackdrop.takeIf { captureGlass },
    ) {
        PersistentSideHeader(navController, navigationPosition,
            pageKey = { currentEntry?.id }, expectsTabs = { expectsDestinationTabs },
            registration = sideRail::registration)
    }
    }
    if (parentGlassHost == null) {
        GlassDialogOverlayHost(glassMenuHost)
        GlassOverlayHost(glassMenuHost)
    }
    }
    }
    }
}
