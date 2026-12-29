package app.n_zik.android.app.shell

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.State
import androidx.compose.ui.unit.Density

import app.n_zik.android.feature.settings.components.common.controls.SettingsFooterMiniPlayerGap
import app.n_zik.android.app.navigation.dock.FloatingDockDimensions
import app.n_zik.android.app.navigation.dock.classicDockGeometry
import app.n_zik.android.app.navigation.dock.floatingDockGeometry
import app.n_zik.android.app.navigation.nav.GlassNavigationBarHeight
import app.n_zik.android.app.navigation.nav.GlassNavigationPlayerGap
import app.n_zik.android.feature.player.components.miniplayer.APP_HEADER_HEIGHT
import app.n_zik.android.feature.player.components.miniplayer.MINI_PLAYER_TOP_GAP
import app.n_zik.android.feature.player.components.miniplayer.NativeMiniPlayerNavigationGap
import app.n_zik.android.feature.player.components.miniplayer.miniPlayerSideInset
import app.n_zik.android.feature.player.components.miniplayer.miniPlayerTopInset
import app.n_zik.android.feature.player.components.miniplayer.miniPlayerBottomPadding
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.app.navigation.dock.FloatingDockEnvironment
import app.n_zik.android.app.navigation.dock.FloatingDockGeometry

internal class MainActivityPlayerLayout(
    val bottomPadding: State<Dp>,
    val topInsetPx: State<Float>,
    val targetBottomPadding: Dp,
    val targetTopInsetPx: Float,
    val statusBarTopPx: Int,
    val collapsedHeight: Dp,
    val headerHideRangePx: Float,
    val settingsFooterClearance: Dp,
    val safeStartInset: Dp,
    val safeEndInset: Dp,
    val startInset: Dp,
    val endInset: Dp,
    val dockSafeWidth: Dp,
    val dockGeometry: () -> FloatingDockGeometry,
)

@Composable
internal fun rememberMainActivityPlayerLayout(
    density: Density,
    safeDrawingInsets: WindowInsets,
    maxWidth: Dp,
    playerPos: PlayerPosition,
    hasNavBar: Boolean,
    hasSideNavBarVisible: Boolean,
    areBarsHidden: Boolean,
    isFloatingNavBar: Boolean,
    isIconOnlyNav: Boolean,
    isLandscape: Boolean,
    navBarBottomPad: Dp,
    topNavBarPx: Int,
    bottomDp: Dp,
    glassNavigation: Boolean,
    classicDock: Boolean,
    topDock: Boolean,
    floatingDock: FloatingDockEnvironment,
    settingsFooterHeight: Int?,
    dockProgress: () -> Float,
): MainActivityPlayerLayout {
    val navigationPlayerGap = if (glassNavigation) GlassNavigationPlayerGap else NativeMiniPlayerNavigationGap
    val appHeaderHeight = if (hasSideNavBarVisible) 0.dp else APP_HEADER_HEIGHT
    val targetPlayerPadBottom = miniPlayerBottomPadding(
        playerPos, hasNavBar, isFloatingNavBar, classicDock, glassNavigation,
        isIconOnlyNav, isLandscape, navBarBottomPad, navigationPlayerGap, bottomDp,
    )
    // CustomBottomSheet animates the complete anchor, including top/bottom switches.
    val playerPadBottom = rememberUpdatedState(targetPlayerPadBottom)

    val isTopPlayer = playerPos == PlayerPosition.Top
    val settingsFooterClearance = footerClearance(isTopPlayer, settingsFooterHeight, density)
    val dockExpandedNavHeight = FloatingDockDimensions.expandedHeight.dp
    val dockSafeWidth = maxWidth - with(density) {
        (safeDrawingInsets.getLeft(density, LayoutDirection.Ltr) +
            safeDrawingInsets.getRight(density, LayoutDirection.Ltr)).toDp()
    }
    val dockExpandedMiniHeight = FloatingDockDimensions.expandedMiniHeight.dp
    val classicNavHeight = if (glassNavigation) GlassNavigationBarHeight else Dimensions.navigationBarHeight - 10.dp
    val dockGeometry = {
        if (classicDock || topDock) classicDockGeometry(dockSafeWidth.value,
            if (topDock) with(density) { topNavBarPx.toDp().value } else classicNavHeight.value,
            dockExpandedMiniHeight.value, floatingDock.hasAttachedMini, dockProgress(),
            expandedGap = if (glassNavigation) GlassNavigationPlayerGap.value else FloatingDockDimensions.componentGap)
        else floatingDockGeometry(dockSafeWidth.value, dockExpandedNavHeight.value,
            dockExpandedMiniHeight.value, floatingDock.hasBottomMini, dockProgress(),
            hasSearch = false)
    }
    val statusBarTopPx = safeDrawingInsets.getTop(density)
    val targetPlayerTopInsetPx = density.playerTopInsetPx(
        statusBarTopPx, areBarsHidden, hasNavBar, appHeaderHeight, topNavBarPx, hasSideNavBarVisible,
    )
    val playerTopInsetPx = rememberUpdatedState(targetPlayerTopInsetPx)
    val collapsedPlayerHeight = Dimensions.collapsedPlayer
    val (playerSafeStartInset, playerSafeEndInset, playerStartInset, playerEndInset) =
        playerHorizontalInsets(density, safeDrawingInsets, areBarsHidden)
    // Only the header leaves; the top navigation row remains below the status bar.
    val headerHideRangePx = with(density) { appHeaderHeight.toPx() }
    return MainActivityPlayerLayout(
        bottomPadding = playerPadBottom,
        topInsetPx = playerTopInsetPx,
        targetBottomPadding = targetPlayerPadBottom,
        targetTopInsetPx = targetPlayerTopInsetPx,
        statusBarTopPx = statusBarTopPx,
        collapsedHeight = collapsedPlayerHeight,
        headerHideRangePx = headerHideRangePx,
        settingsFooterClearance = settingsFooterClearance,
        safeStartInset = playerSafeStartInset,
        safeEndInset = playerSafeEndInset,
        startInset = playerStartInset,
        endInset = playerEndInset,
        dockSafeWidth = dockSafeWidth,
        dockGeometry = dockGeometry,
    )
}

@Composable
private fun Density.playerTopInsetPx(
    statusBarTopPx: Int,
    areBarsHidden: Boolean,
    hasNavBar: Boolean,
    appHeaderHeight: Dp,
    topNavBarPx: Int,
    hasSideNavBarVisible: Boolean,
): Float = miniPlayerTopInset(
    statusBarTop = statusBarTopPx.toDp(),
    barsHidden = areBarsHidden,
    hasTopNavBar = NavigationBarPosition.Top.isCurrent() && hasNavBar,
    headerHeight = appHeaderHeight,
    topNavBarHeight = topNavBarPx.toDp(),
    gap = if (hasSideNavBarVisible) 0.dp else MINI_PLAYER_TOP_GAP,
).toPx()

@Composable
private fun playerHorizontalInsets(
    density: Density,
    safeDrawingInsets: WindowInsets,
    areBarsHidden: Boolean,
): PlayerHorizontalInsets {
    val railWidth = if (areBarsHidden) 0.dp else Dimensions.navigationRailWidth
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val leftSafeInset = with(density) { safeDrawingInsets.getLeft(density, LayoutDirection.Ltr).toDp() }
    val rightSafeInset = with(density) { safeDrawingInsets.getRight(density, LayoutDirection.Ltr).toDp() }
    val playerSafeStartInset = if (isRtl) rightSafeInset else leftSafeInset
    val playerSafeEndInset = if (isRtl) leftSafeInset else rightSafeInset
    val playerStartInset = miniPlayerSideInset(
        railWidth = if ((if (isRtl) NavigationBarPosition.Right else NavigationBarPosition.Left).isCurrent()) railWidth else 0.dp,
        safeInset = playerSafeStartInset,
    )
    val playerEndInset = miniPlayerSideInset(
        railWidth = if ((if (isRtl) NavigationBarPosition.Left else NavigationBarPosition.Right).isCurrent()) railWidth else 0.dp,
        safeInset = playerSafeEndInset,
    )
    return PlayerHorizontalInsets(playerSafeStartInset, playerSafeEndInset, playerStartInset, playerEndInset)
}

private data class PlayerHorizontalInsets(val safeStart: Dp, val safeEnd: Dp, val start: Dp, val end: Dp)

private fun footerClearance(isTopPlayer: Boolean, settingsFooterHeight: Int?, density: Density): Dp {
    return if (!isTopPlayer && settingsFooterHeight != null) {
        with(density) { settingsFooterHeight.toDp() } + SettingsFooterMiniPlayerGap
    } else 0.dp
}
