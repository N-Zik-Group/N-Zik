package app.n_zik.android.app.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.feature.player.components.miniplayer.MINI_PLAYER_TOP_GAP
import app.n_zik.android.feature.player.components.miniplayer.miniPlayerTopDockPaddingPx
import app.n_zik.android.feature.player.components.miniplayer.miniPlayerTopPaddingPx
import app.n_zik.android.feature.home.screen.header.HomeTopMiniPlayerAnchorState
import app.n_zik.android.feature.home.screen.header.miniPrecedesHomeHeader

internal data class MainActivityTopMiniPlayer(
    val homeAnchor: HomeTopMiniPlayerAnchorState,
    val topPadding: (() -> Dp)?,
    val placementKey: Pair<Any, Dp?>?,
)

@Composable
internal fun rememberMainActivityTopMiniPlayer(
    playerLayout: MainActivityPlayerLayout,
    density: Density,
    dockProgress: State<Float>,
    dockPresence: State<Float>,
    topBarOffset: State<Float>,
    topNavBarPx: Int,
    hasAttachedMini: Boolean,
    retainTopMiniBelowNavigation: Boolean,
    isTopPlayer: Boolean,
    hasSideNavBarVisible: Boolean,
    areBarsHidden: Boolean,
    hasMedia: Boolean,
    isHomeDestination: Boolean,
): MainActivityTopMiniPlayer {
    val basePlayerTopPadding = baseMiniPadding(
        isTopPlayer, density, retainTopMiniBelowNavigation, hasAttachedMini, playerLayout,
        topBarOffset, topNavBarPx, dockProgress, dockPresence, areBarsHidden,
    )

    val homeTopMiniBase = rememberUpdatedState(
        if (hasMedia) basePlayerTopPadding else null
    )
    val homeTopMiniGap = rememberUpdatedState(
        if (areBarsHidden || hasSideNavBarVisible) 0.dp else MINI_PLAYER_TOP_GAP
    )
    val miniBeforeHomeHeaderHeight = rememberUpdatedState<(() -> Dp)?>(
        if (hasMedia && miniPrecedesHomeHeader(
                retainTopMiniBelowNavigation, areBarsHidden,
            )
        ) {
            { playerLayout.dockGeometry().miniHeight.dp }
        } else null
    )
    // Read the fold clock where the header uses the height, outside the root composition.
    val miniBeforeHomeHeader = remember {
        derivedStateOf { miniBeforeHomeHeaderHeight.value?.invoke() }
    }
    val homeTopMiniAnchor = remember {
        HomeTopMiniPlayerAnchorState(homeTopMiniBase, homeTopMiniGap, miniBeforeHomeHeader)
    }
    val homeMiniPlacementKey by remember(homeTopMiniAnchor) {
        derivedStateOf { homeTopMiniAnchor.placementKey() }
    }
    val sideHomeMiniGap = if (hasSideNavBarVisible) MINI_PLAYER_TOP_GAP else 0.dp
    val homeMiniTopInset = remember(homeTopMiniAnchor, homeMiniPlacementKey, sideHomeMiniGap) {
        homeTopMiniAnchor.miniTopInsetProvider(panelGap = sideHomeMiniGap)
    }
    val playerTopPadding = resolveMiniPadding(
        basePlayerTopPadding, isHomeDestination, retainTopMiniBelowNavigation, areBarsHidden, homeMiniTopInset,
    )
    return MainActivityTopMiniPlayer(
        homeAnchor = homeTopMiniAnchor,
        topPadding = playerTopPadding,
        placementKey = homeMiniPlacementKey.takeIf {
            isHomeDestination && isTopPlayer && !retainTopMiniBelowNavigation && !areBarsHidden
        },
    )
}

private fun resolveMiniPadding(
    basePlayerTopPadding: (() -> Dp)?,
    isHomeDestination: Boolean,
    retainTopMiniBelowNavigation: Boolean,
    areBarsHidden: Boolean,
    homeMiniTopInset: () -> Dp?,
): (() -> Dp)? {
    return basePlayerTopPadding?.let { base ->
        {
            if (isHomeDestination && !retainTopMiniBelowNavigation && !areBarsHidden)
                homeMiniTopInset() ?: base()
            else base()
        }
    }
}

private fun baseMiniPadding(
    isTopPlayer: Boolean,
    density: Density,
    retainTopMiniBelowNavigation: Boolean,
    hasAttachedMini: Boolean,
    playerLayout: MainActivityPlayerLayout,
    topBarOffset: State<Float>,
    topNavBarPx: Int,
    dockProgress: State<Float>,
    dockPresence: State<Float>,
    areBarsHidden: Boolean,
): (() -> Dp)? {
    return if (isTopPlayer) {
        {
            with(density) {
                if (retainTopMiniBelowNavigation && hasAttachedMini) {
                    miniPlayerTopDockPaddingPx(
                        insetPx = playerLayout.topInsetPx.value,
                        scrollOffsetPx = topBarOffset.value,
                        headerHeightPx = playerLayout.headerHideRangePx,
                        navHeightPx = topNavBarPx.toFloat(),
                        miniHeightPx = playerLayout.dockGeometry().miniHeight.dp.toPx(),
                        gapPx = MINI_PLAYER_TOP_GAP.toPx(),
                        fold = dockProgress.value * dockPresence.value,
                    ).toDp()
                } else miniPlayerTopPaddingPx(
                    insetPx = playerLayout.topInsetPx.value,
                    scrollOffsetPx = topBarOffset.value,
                    hideRangePx = playerLayout.headerHideRangePx,
                    collapsedHeightPx = playerLayout.collapsedHeight.toPx(),
                    retainedTopInsetPx = (playerLayout.topInsetPx.value - playerLayout.headerHideRangePx)
                        .coerceAtLeast(playerLayout.statusBarTopPx.toFloat()),
                    barsHidden = areBarsHidden,
                ).toDp()
            }
        }
    } else null
}
