package app.n_zik.android.components.player.miniplayer

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import app.n_zik.android.components.navigation.nav.GlassNavigationBarHeight
import app.n_zik.android.enums.player.PlayerPosition
import app.n_zik.android.ui.styling.Dimensions

internal val NativeMiniPlayerNavigationGap = 4.dp

internal fun landscapeMiniPlayerBottomPadding(
    safeBottomInset: Dp,
    dockBottomPadding: Dp = 0.dp,
    dockPresence: Float = 0f,
): Dp = lerp(safeBottomInset + NativeMiniPlayerNavigationGap, dockBottomPadding, dockPresence)

internal fun miniPlayerBottomPadding(
    playerPos: PlayerPosition,
    hasNavBar: Boolean,
    isFloatingNavBar: Boolean,
    classicDock: Boolean,
    glassNavigation: Boolean,
    isIconOnlyNav: Boolean,
    isLandscape: Boolean,
    navBarBottomPad: Dp,
    navigationPlayerGap: Dp,
    bottomDp: Dp,
): Dp = when {
    playerPos != PlayerPosition.Bottom -> 5.dp
    hasNavBar && isFloatingNavBar -> {
        val barHeight = when {
            glassNavigation -> GlassNavigationBarHeight
            isIconOnlyNav -> Dimensions.floatingNavBarIconOnlyHeight
            else -> Dimensions.floatingNavBarHeight
        }
        barHeight + navBarBottomPad + navigationPlayerGap
    }
    hasNavBar && classicDock -> {
        val barHeight = if (glassNavigation) GlassNavigationBarHeight else Dimensions.standardNavBarHeight
        barHeight + navBarBottomPad + navigationPlayerGap
    }
    isLandscape -> landscapeMiniPlayerBottomPadding(bottomDp)
    isFloatingNavBar -> navBarBottomPad
    else -> navBarBottomPad + 5.dp
}
