package app.n_zik.android.app.navigation.graph

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import app.n_zik.android.LocalBottomBarOffset
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalTopBarOffset
import app.n_zik.android.app.navigation.dock.LocalFloatingDock
import app.n_zik.android.app.navigation.dock.PersistentHorizontalNavigation
import app.n_zik.android.app.navigation.header.AppHeader
import app.n_zik.android.app.navigation.header.AppHeaderOverlay
import app.n_zik.android.app.navigation.header.LocalHeaderProfileFace
import app.n_zik.android.app.navigation.header.LocalSideHeaderMenuTrigger
import app.n_zik.android.app.navigation.header.LocalSideHeaderSearchProgress
import app.n_zik.android.app.navigation.header.LocalUnifiedTopGlassSurface
import app.n_zik.android.app.navigation.header.headerSearchJoinProgress
import app.n_zik.android.app.navigation.header.navigationStatusColor
import app.n_zik.android.app.navigation.header.rememberHeaderProfileFace
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.app.navigation.policy.LocalSettingsBackNavigation
import app.n_zik.android.app.navigation.policy.ScreenTransitions
import app.n_zik.android.app.navigation.policy.SettingsBackNavigation
import app.n_zik.android.app.navigation.policy.currentSearchShortcutRoute
import app.n_zik.android.app.navigation.policy.shouldShowSearchShortcut
import app.n_zik.android.app.navigation.rail.LocalSideRail
import app.n_zik.android.app.navigation.rail.PersistentSideHeader
import app.n_zik.android.app.navigation.rail.SideRailState
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.data.settings.clearPreference
import app.n_zik.android.data.settings.disableNavigationBackStackKey
import app.n_zik.android.data.settings.homeScreenTabIndexKey
import app.n_zik.android.data.settings.playerPositionKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.transitionEffectKey
import app.n_zik.android.design.glass.artwork.PublishGlassArtworkTint
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.dialog.GlassDialogOverlayHost
import app.n_zik.android.design.glass.dialog.GlassModalContent
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.surfaces.GlassNavigationContent
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.overlay.GlassOverlayHost
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassRenderer
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassScope
import app.n_zik.android.design.glass.policy.glassRenderer
import app.n_zik.android.design.glass.policy.glassScopeForRoute
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.navigationSurfaceColor
import app.n_zik.android.design.theme.appearanceBackground
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.feature.home.screen.header.HomeTopContentCover
import app.n_zik.android.feature.home.screen.header.LocalDrawHomeGlassPane
import app.n_zik.android.feature.home.screen.header.LocalHomeGlassInAppHeader
import app.n_zik.android.feature.home.screen.header.LocalHomeTopDockFoldProgress
import app.n_zik.android.feature.home.screen.header.LocalHomeTopMiniPlayerAnchor
import app.n_zik.android.feature.home.screen.header.LocalSharedHomeHeaderGlass
import app.n_zik.android.feature.home.screen.header.SharedHomeHeaderGlass
import app.n_zik.android.feature.home.screen.header.rememberSharedHomeHeaderGlass
import app.n_zik.android.feature.home.screen.header.usesSharedHomeHeaderGlass
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.feature.search.components.feedback.SearchResultsViewport
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.integration.discord.settings.DiscordUiState
import app.n_zik.android.app.navigation.dock.FloatingDockEnvironment
import app.n_zik.android.feature.home.screen.header.HomeTopMiniPlayerAnchorState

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
    val captures = BindNavigationBackdrops(
        glassSettings, glassMenuHost, parentGlassHost, pageBackdrop, overlayBackdrop,
    )
    val captureGlass = captures.page
    val transitionEffect by rememberPreference(transitionEffectKey, TransitionEffect.Fade)

    // Clearing homeScreenTabIndex in opening app.
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        if (preview == null) clearPreference(context, homeScreenTabIndexKey)
    }

    val transitions = remember(transitionEffect) { ScreenTransitions(transitionEffect) }

    val disableBackStack by rememberPreference(disableNavigationBackStackKey, false)
    val expectsDestinationTabs = expectsTabs(hasPageNavBar, currentEntry)
    val settingsBackNavigation = remember(navController) {
        SettingsBackNavigation { currentEntry?.destination?.route }
    }
    val isHome = currentEntry?.destination?.route?.startsWith(NavRoutes.home.name) ?: true
    val home = rememberHomeHeader(isHome, navigationPosition, glassSettings)
    val isRewind = isRewindRoute(currentEntry?.destination?.route)

    val interceptBackToHome = disableBackStack && !isHome && !settingsBackNavigation.hasNestedBackStack
    AppBackToHomeEffect(navController, settingsBackNavigation, currentEntry, interceptBackToHome)

    val header = rememberNavigationHeader(hasSideNavBarVisible, isRewind)
    val topBarOffsetState = header.topBarOffsetState
    val navBaseColor = navigationSurfaceColor()
    val homeTopMiniAnchor = LocalHomeTopMiniPlayerAnchor.current

    CompositionLocalProvider(
        LocalSideRail provides sideRail,
        LocalHeaderProfileFace provides headerProfileFace,
        LocalSideHeaderMenuTrigger provides sideHeaderMenuTrigger,
        LocalSideHeaderSearchProgress provides sideHeaderSearchProgress,
        LocalSettingsBackNavigation provides settingsBackNavigation,
        LocalSharedHomeHeaderGlass provides home.glass,
        LocalDrawHomeGlassPane provides home.useGlass,
        LocalHomeGlassInAppHeader provides home.drawHeader,
        LocalUnifiedTopGlassSurface provides unifiedTopBackdrop.takeIf {
            hasTopNavBarVisible && glassSettings.usesGlassMaterial(GlassArea.Nav)
        },
        LocalGlassMenuHost provides glassMenuHost,
        LocalHomeTopDockFoldProgress provides {
            if (hasTopNavBarVisible) horizontalDock?.navigationProgress ?: 0f else 0f
        },
    ) {
        header.ProvideHeaderInsets(hasSideNavBarVisible) {
            NavigationFrame(
                glassMenuHost, parentGlassHost == null, currentEntry?.id, captures, overlayBackdrop,
                navigationPosition, pageBackdrop, navController, sideRail, { currentEntry?.id }, expectsDestinationTabs,
            ) { overlayModifier, horizontal ->
                AppHeaderOverlay(
                    modifier = header.statusFill(
                        overlayModifier, hasTopNavBarVisible, hasSideNavBarVisible, isHome, glassSettings, navBaseColor,
                    ),
                    headerClipBottomPx = if (hasTopNavBarVisible) header::top else null,
                    navigation = {
                        if (horizontal) CompositionLocalProvider(
                            LocalGlassBackdrop provides pageBackdrop.takeIf { captureGlass },
                        ) {
                            PersistentHorizontalNavigation(
                                position = navigationPosition,
                                pageKey = { currentEntry?.id },
                                expectsTabs = { expectsDestinationTabs },
                                registration = { horizontalDock?.state?.registration(it) },
                                hidden = header.hideTopBar,
                                topPx = header::top,
                                bottomOffsetPx = { horizontalBottomOffset.value },
                            )
                        }
                    },
                    // Expanded Top chrome covers the fixed mini-player gap. The compact dock
                    // keeps its own surface and lets page content show around the capsule.
                    topContentCover = {
                        home.TopCover(
                            glassSettings, pageBackdrop, header, homeTopMiniAnchor, horizontalDock,
                            isHome, hasTopNavBarVisible,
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
                            LocalGlassScope provides glassScopeForRoute(currentEntry?.destination?.route),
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
                                    miniPlayer = miniPlayer,
                                    transitionEffect = { transitionEffect },
                                    pendingShortcutTab = { pendingShortcutTab },
                                    pendingShortcutDelivery = { pendingShortcutDelivery },
                                    acknowledgeShortcut = { acknowledgeShortcut },
                                    modalBottomSheetPage = { content -> navController.ModalBottomSheetPage(content) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun BindNavigationBackdrops(
    glassSettings: GlassSettings,
    glassMenuHost: GlassMenuHostState,
    parentGlassHost: GlassMenuHostState?,
    pageBackdrop: LayerBackdrop,
    overlayBackdrop: LayerBackdrop,
): NavigationCaptures {
    val preview = LocalThemePreview.current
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
    return NavigationCaptures(captureGlass, captureMiniChrome, captureNavigationOverlay)
}

private data class NavigationCaptures(val page: Boolean, val miniPlayer: Boolean, val overlay: Boolean)

@Composable
private fun NavHostController.ModalBottomSheetPage(content: @Composable () -> Unit) {
    NavigationSheetDestination(
        onDismiss = {
            if (currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED)
                popBackStack()
        },
        content = content,
    )
}

private fun expectsTabs(hasPageNavBar: Boolean, currentEntry: NavBackStackEntry?): Boolean {
    return hasPageNavBar && currentEntry?.let { entry ->
        !entry.destination.route.orEmpty().startsWith("${NavRoutes.artist.name}/") ||
            !isDeviceArtistId(entry.arguments?.getString("id").orEmpty())
    } != false
}

private data class HomeHeader(
    val quickPicks: Boolean,
    val useGlass: Boolean,
    val glass: SharedHomeHeaderGlass?,
    val drawHeader: Boolean,
)

@Composable
private fun rememberHomeHeader(
    isHome: Boolean,
    navigationPosition: NavigationBarPosition,
    glassSettings: GlassSettings,
): HomeHeader {
    val preview = LocalThemePreview.current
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
    return HomeHeader(isQuickPicks, useSharedHomeGlass, sharedHomeGlass, drawSharedHeader)
}

private fun isRewindRoute(route: String?): Boolean =
    route == NavRoutes.rewind.name || route?.startsWith("${NavRoutes.rewind.name}?") == true

@Composable
private fun HomeHeader.TopCover(
    glassSettings: GlassSettings,
    pageBackdrop: LayerBackdrop,
    header: NavigationHeaderState,
    homeTopMiniAnchor: HomeTopMiniPlayerAnchorState?,
    horizontalDock: FloatingDockEnvironment?,
    isHome: Boolean,
    hasTopNavBarVisible: Boolean,
) {
    HomeTopContentCover(
        sharedHomeGlass = glass.takeIf { drawHeader },
        glassSettings = glassSettings,
        pageBackdrop = pageBackdrop,
        headerRowHeightPx = header.headerRowHeightPx,
        statusBarTopPx = header.statusBarTopPx.toFloat(),
        topBarOffsetState = header.topBarOffsetState,
        homeTopMiniAnchor = homeTopMiniAnchor,
        showCompactCover = isHome && !quickPicks && hasTopNavBarVisible,
        navigationProgress = { horizontalDock?.navigationProgress ?: 0f },
    )
}

@UnstableApi
@Composable
private fun NavigationFrame(
    glassMenuHost: GlassMenuHostState,
    ownsHost: Boolean,
    focusSessionKey: String?,
    captures: NavigationCaptures,
    overlayBackdrop: LayerBackdrop,
    navigationPosition: NavigationBarPosition,
    pageBackdrop: LayerBackdrop,
    navController: NavHostController,
    sideRail: SideRailState,
    pageKey: () -> String?,
    expectsDestinationTabs: Boolean,
    content: @Composable (Modifier, Boolean) -> Unit,
) {
    val horizontal = navigationPosition.isHorizontal || navigationPosition.isFloating
    Box(Modifier.fillMaxSize()) {
        GlassModalContent(glassMenuHost, manageFocus = ownsHost, focusSessionKey = focusSessionKey) {
            GlassNavigationContent(glassMenuHost, enabled = captures.miniPlayer, modifier = Modifier.appearanceBackground()) {
                // The page-only capture cannot cover the header: a fully expanded menu would
                // sample transparent pixels over the header and expose its unblurred icons.
                // Keep this outer capture separate so header glass still samples pageBackdrop.
                // The transparent header also needs the root appearance background inside
                // the capture, or its gaps expose an abrupt optical boundary above the page.
                val overlay = Modifier.fillMaxSize().then(
                    if (captures.overlay) Modifier.layerBackdrop(
                        overlayBackdrop,
                        frozen = { !glassMenuHost.hasOverlays },
                    ).appearanceBackground() else Modifier
                )
                content(overlay, horizontal)
                if (!horizontal) CompositionLocalProvider(
                    LocalGlassBackdrop provides pageBackdrop.takeIf { captures.page },
                ) {
                    PersistentSideHeader(
                        navController, navigationPosition,
                        pageKey = pageKey, expectsTabs = { expectsDestinationTabs },
                        registration = sideRail::registration,
                    )
                }
            }
            if (ownsHost) {
                GlassDialogOverlayHost(glassMenuHost)
                GlassOverlayHost(glassMenuHost)
            }
        }
    }
}
