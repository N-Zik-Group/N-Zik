package app.n_zik.android.app.navigation.graph

import android.content.res.Configuration
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.n_zik.android.LocalTopBarOffset
import app.n_zik.android.app.navigation.header.LocalAppHeaderContentInset
import app.n_zik.android.app.navigation.header.LocalAppHeaderInitialContentInset
import app.n_zik.android.app.navigation.header.LocalAppHeaderOverlayInset
import app.n_zik.android.app.navigation.header.appHeaderContentInsetPx
import app.n_zik.android.app.navigation.header.appHeaderOverlayTopPx
import app.n_zik.android.app.navigation.header.topNavigationStatusFill
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.layout.LANDSCAPE_BARS_ANIMATION_MS
import app.n_zik.android.design.layout.hideBarsInLandscapeMobile
import app.n_zik.android.design.layout.isLandscapeBarlessScreen
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.home.screen.header.LocalHomeLandscapeTopCover
import app.n_zik.android.feature.home.screen.header.LocalHomeTopCover
import app.n_zik.android.feature.player.components.miniplayer.APP_HEADER_HEIGHT

internal class NavigationHeaderState(
    val isBarlessScreen: Boolean,
    val hideTopBar: Boolean,
    val headerProgress: State<Float>,
    val statusBarTopPx: Int,
    val statusBarLeftPx: Int,
    val statusBarRightPx: Int,
    val headerRowHeightPx: Float,
    val topBarOffsetState: State<Float>,
) {
    fun top(): Int = appHeaderOverlayTopPx(headerRowHeightPx, statusBarTopPx.toFloat(), topBarOffsetState.value).toInt()
}

@Composable
internal fun rememberNavigationHeader(
    hasSideNavBarVisible: Boolean,
    isRewind: Boolean,
): NavigationHeaderState {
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
    val statusBarLeftPx = WindowInsets.safeDrawing.getLeft(density, LayoutDirection.Ltr)
    val statusBarRightPx = WindowInsets.safeDrawing.getRight(density, LayoutDirection.Ltr)
    val headerRowHeightPx = with(density) { (if (hasSideNavBarVisible) 0.dp else APP_HEADER_HEIGHT).toPx() }
    val headerHeightPx = with(density) { (if (hasSideNavBarVisible) 0.dp else APP_HEADER_HEIGHT).roundToPx() } + statusBarTopPx
    val scrollTopBarOffset = LocalTopBarOffset.current
    val topBarOffsetState = remember(headerHeightPx, scrollTopBarOffset, hasSideNavBarVisible) {
        derivedStateOf {
            if (hasSideNavBarVisible) 0f
            else if (toggleDrivesHeader.value) -(1f - headerProgress.value) * headerHeightPx
            // Rewind slide is additive: 0 on every normal screen, -headerHeight on the deck
            else scrollTopBarOffset.value - (1f - rewindHeaderProgress.value) * headerHeightPx
        }
    }
    return NavigationHeaderState(
        isBarlessScreen, hideTopBar, headerProgress, statusBarTopPx, statusBarLeftPx, statusBarRightPx,
        headerRowHeightPx, topBarOffsetState,
    )
}

@Composable
internal fun NavigationHeaderState.ProvideHeaderInsets(
    hasSideNavBarVisible: Boolean,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalHomeTopCover provides (isBarlessScreen || hasSideNavBarVisible),
        LocalHomeLandscapeTopCover provides isBarlessScreen,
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
        content = content,
    )
}

@Composable
internal fun NavigationHeaderState.statusFill(
    modifier: Modifier,
    hasTopNavBarVisible: Boolean,
    hasSideNavBarVisible: Boolean,
    isHome: Boolean,
    glassSettings: GlassSettings,
    navBaseColor: Color,
): Modifier {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val bannerMaterial = glassSettings.usesGlassMaterial(GlassArea.TopBar)
    return modifier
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
        )
}
