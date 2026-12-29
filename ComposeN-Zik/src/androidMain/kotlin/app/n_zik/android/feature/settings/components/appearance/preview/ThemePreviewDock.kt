package app.n_zik.android.feature.settings.components.appearance.preview

import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import app.n_zik.android.app.navigation.dock.FloatingDockDimensions
import app.n_zik.android.app.navigation.dock.FloatingDockEnvironment
import app.n_zik.android.app.navigation.dock.FloatingDockGeometry
import app.n_zik.android.app.navigation.dock.FloatingDockState
import app.n_zik.android.app.navigation.dock.classicDockGeometry
import app.n_zik.android.app.navigation.dock.dockHasAttachedMini
import app.n_zik.android.app.navigation.dock.floatingDockGeometry
import app.n_zik.android.app.navigation.nav.GlassNavigationBarHeight
import app.n_zik.android.app.navigation.nav.GlassNavigationPlayerGap
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.data.settings.navigationBarPositionKey
import app.n_zik.android.data.settings.playerPositionKey
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.theme.ProvideAppearanceAnimationClock
import app.n_zik.android.feature.home.screen.header.HomeTopMiniPlayerAnchorState
import app.n_zik.android.feature.player.components.miniplayer.APP_HEADER_HEIGHT
import app.n_zik.android.feature.player.components.miniplayer.MINI_PLAYER_TOP_GAP
import app.n_zik.android.feature.player.components.miniplayer.miniPlayerSideInset
import app.n_zik.android.feature.player.components.miniplayer.miniPlayerTopInset
import app.n_zik.android.feature.player.components.sheet.CustomBottomSheet
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.feature.player.screen.miniplayer.MiniPlayer
import app.n_zik.android.feature.player.screen.scene.Player
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.playback.controls.LocalPlaybackPositionClock
import app.n_zik.android.playback.controls.rememberPlaybackPositionClock

internal data class PreviewDock(
    val navPosition: NavigationBarPosition,
    val topPlayer: Boolean,
    val hasTabs: Boolean,
    val environment: FloatingDockEnvironment,
    val isHome: Boolean,
    val glassNav: Boolean,
    val navBottomPadding: Dp,
)

@Composable
internal fun rememberPreviewDock(
    theme: ThemePreviewAppearance,
    nav: NavHostController,
    fullPlayer: Boolean,
): PreviewDock {
    val navPosition = (theme.preferences[navigationBarPositionKey] as? String)?.let { position ->
        NavigationBarPosition.entries.firstOrNull { it.name == position }
    } ?: NavigationBarPosition.BottomFloating

    val topPlayer = theme.preferences[playerPositionKey] == PlayerPosition.Top.name
    val dockState = remember { FloatingDockState() }
    val dockProgress = remember { mutableStateOf(0f) }
    val currentEntry by nav.currentBackStackEntryAsState()
    val hasTabs = !fullPlayer && dockState.hasDock(currentEntry?.id)
    val topDock = navPosition == NavigationBarPosition.Top
    val classicDock = navPosition == NavigationBarPosition.Bottom || topDock
    val dock = FloatingDockEnvironment(
        dockState, currentEntry?.id, navPosition.isHorizontal, dockProgress, !topPlayer,
        classic = classicDock,
        floating = navPosition.isFloating,
        attachedMini = dockHasAttachedMini(true, navPosition, if (topPlayer) PlayerPosition.Top else PlayerPosition.Bottom),
    )
    val glassNav = theme.glass.usesGlassMaterial(GlassArea.Nav)
    val navBottomPadding = Dimensions.navBarBottomPadding(navPosition.isFloating)
    val isHome = currentEntry?.destination?.route?.startsWith(NavRoutes.home.name) == true
    return PreviewDock(navPosition, topPlayer, hasTabs, dock, isHome, glassNav, navBottomPadding)
}

@Composable
internal fun previewDockGeometry(
    preview: PreviewDock,
    safeWidth: Dp,
    topNavHeight: Dp,
): FloatingDockGeometry {
    val dock = preview.environment
    val topDock = preview.navPosition == NavigationBarPosition.Top
    val glassNav = preview.glassNav
    return if (dock.classic) {
        classicDockGeometry(
            safeWidth.value,
            (if (topDock) topNavHeight else if (glassNav) GlassNavigationBarHeight else Dimensions.navigationBarHeight - 10.dp).value,
            FloatingDockDimensions.expandedMiniHeight,
            dock.hasAttachedMini, 0f,
            expandedGap = if (glassNav) GlassNavigationPlayerGap.value else FloatingDockDimensions.componentGap,
        )
    } else {
        floatingDockGeometry(safeWidth.value, FloatingDockDimensions.expandedHeight,
            FloatingDockDimensions.expandedMiniHeight, dock.hasBottomMini, 0f, hasSearch = false)
    }
}

internal fun PreviewDock.bottomPadding(dockGeometry: FloatingDockGeometry): Dp {
    return when {
        topPlayer -> 5.dp
        navPosition.isBottomType -> navBottomPadding + if (hasTabs) dockGeometry.miniBottomOffset.dp else 0.dp
        else -> navBottomPadding + 5.dp
    }
}

internal class PreviewTopAnchor(
    val homeAnchor: HomeTopMiniPlayerAnchorState,
    val topPadding: (() -> Dp)?,
    val placementKey: List<Any?>,
)

internal fun previewTopInset(
    navPosition: NavigationBarPosition,
    hasTabs: Boolean,
    safePadding: PaddingValues,
    topNavHeight: Dp,
): Dp = miniPlayerTopInset(
    statusBarTop = safePadding.calculateTopPadding(),
    barsHidden = false,
    hasTopNavBar = hasTabs && navPosition == NavigationBarPosition.Top,
    headerHeight = if (navPosition.isHorizontal) APP_HEADER_HEIGHT else 0.dp,
    topNavBarHeight = topNavHeight,
    gap = if (navPosition.isHorizontal) MINI_PLAYER_TOP_GAP else 0.dp,
)

@Composable
internal fun rememberPreviewTopAnchor(
    preview: PreviewDock,
    safePadding: PaddingValues,
    topNavHeight: Dp,
    dockGeometry: FloatingDockGeometry,
): PreviewTopAnchor {
    val navPosition = preview.navPosition
    val hasTabs = preview.hasTabs
    val topPlayer = preview.topPlayer
    val topInset = previewTopInset(navPosition, hasTabs, safePadding, topNavHeight)
    val baseInset: () -> Dp = { topInset }
    val baseTopInset = rememberUpdatedState<(() -> Dp)?>(if (topPlayer) baseInset else null)
    val topGap = rememberUpdatedState(if (navPosition.isHorizontal) MINI_PLAYER_TOP_GAP else 0.dp)
    val retainTopMiniBelowNavigation = navPosition == NavigationBarPosition.Top && hasTabs
    val miniBeforeHeader = rememberUpdatedState<Dp?>(dockGeometry.miniHeight.dp.takeIf { retainTopMiniBelowNavigation })
    val homeAnchor = remember { HomeTopMiniPlayerAnchorState(baseTopInset, topGap, miniBeforeHeader) }
    val homePlacement by remember(homeAnchor) { derivedStateOf { homeAnchor.placementKey() } }
    val sideHomeGap = if (navPosition.isHorizontal) 0.dp else MINI_PLAYER_TOP_GAP
    val homeMiniTopInset = remember(homeAnchor, homePlacement, sideHomeGap) {
        homeAnchor.miniTopInsetProvider(sideHomeGap)
    }
    val useHomeInset = preview.isHome && !retainTopMiniBelowNavigation
    val currentInset: () -> Dp = {
        if (useHomeInset) homeMiniTopInset() ?: topInset else topInset
    }
    return PreviewTopAnchor(
        homeAnchor = homeAnchor,
        topPadding = if (topPlayer) currentInset else null,
        placementKey = listOf(
            preview.environment.pageKey, topPlayer, navPosition, hasTabs, topInset,
            homePlacement.takeIf { useHomeInset && topPlayer },
        ),
    )
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class, ExperimentalComposeUiApi::class)
@AndroidOptIn(UnstableApi::class)
@Composable
internal fun PreviewPlayerSheet(
    nav: NavHostController,
    session: ThemePreviewSession,
    navPosition: NavigationBarPosition,
    fullPlayer: Boolean,
    sheet: PlayerSheetState,
    bottomPadding: Dp,
    anchor: PreviewTopAnchor,
    safePadding: PaddingValues,
    miniHeight: Dp,
    dockGeometry: FloatingDockGeometry,
) {
    val layoutDirection = LocalLayoutDirection.current
    val leftRail = navPosition == NavigationBarPosition.Left
    val rightRail = navPosition == NavigationBarPosition.Right
    val rtl = layoutDirection == LayoutDirection.Rtl
    val positionClock = session.player.rememberPlaybackPositionClock()
    CompositionLocalProvider(LocalPlaybackPositionClock provides positionClock) {
        ProvideAppearanceAnimationClock {
            CustomBottomSheet(
                state = sheet,
                modifier = Modifier.fillMaxWidth(),
                bottomPadding = { bottomPadding },
                topPadding = anchor.topPadding,
                placementKey = anchor.placementKey,
                collapsedStartInset = miniPlayerSideInset(
                    railWidth = if (if (rtl) rightRail else leftRail) Dimensions.navigationRailWidth else 0.dp,
                    safeInset = safePadding.calculateStartPadding(layoutDirection),
                ),
                collapsedEndInset = miniPlayerSideInset(
                    railWidth = if (if (rtl) leftRail else rightRail) Dimensions.navigationRailWidth else 0.dp,
                    safeInset = safePadding.calculateEndPadding(layoutDirection),
                ),
                collapsedContentHeight = miniHeight,
                collapsedHeightProvider = { dockGeometry.miniHeight.dp },
                disableDismiss = true,
                collapsedContent = { MiniPlayer(showPlayer = {}, hidePlayer = {}, navController = nav) },
            ) {
                if (fullPlayer) Player(nav, onDismiss = {})
            }
        }
    }
}
