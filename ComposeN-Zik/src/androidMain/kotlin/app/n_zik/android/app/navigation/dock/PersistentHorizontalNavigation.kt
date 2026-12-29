package app.n_zik.android.app.navigation.dock

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.design.layout.LANDSCAPE_BARS_ANIMATION_MS
import app.n_zik.android.app.navigation.chrome.CommittedNavigationPresentation
import app.n_zik.android.app.navigation.chrome.navigationPresentationInput
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.app.navigation.header.UnifiedTopNavigationGlass
import app.n_zik.android.design.styling.navigationSurfaceColor
import kotlin.math.roundToInt

/** The presentation stays outside NavHost; only the current entry's registered tabs change. */
@Composable
internal fun PersistentHorizontalNavigation(
    position: NavigationBarPosition,
    pageKey: () -> String?,
    expectsTabs: () -> Boolean,
    registration: (String?) -> FloatingDockState.Registration?,
    hidden: Boolean,
    topPx: () -> Int,
    bottomOffsetPx: () -> Float,
    modifier: Modifier = Modifier,
) {
    // Destination registrations publish in SideEffect. Resolve them after NavHost has
    // applied composition, in the same frame's layout, rather than displaying a null
    // registration sampled before an incoming destination was composed.
    val committed = remember { CommittedNavigationPresentation<FloatingDockState.Registration>() }
    SubcomposeLayout(modifier.fillMaxSize()) { constraints ->
        val presentation = committed.resolve(pageKey(), expectsTabs(), registration)
        val navigation = subcompose(Unit) {
            HorizontalNavigationPresentation(position, presentation.registration, hidden, topPx, bottomOffsetPx, presentation.interactive)
        }.map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            navigation.forEach { it.placeRelative(0, 0) }
        }
    }
}

@Composable
private fun HorizontalNavigationPresentation(
    position: NavigationBarPosition,
    registration: FloatingDockState.Registration?,
    hidden: Boolean,
    topPx: () -> Int,
    bottomOffsetPx: () -> Float,
    interactive: Boolean,
) {
    val top = position == NavigationBarPosition.Top
    val imeLiftPx = rememberBottomNavigationImeLift(position)
    val settings = rememberGlassSettings()
    val backdrop = LocalGlassBackdrop.current
    val hasTabs = registration?.present == true
    val lastVisibleRegistration = remember { mutableStateOf<FloatingDockState.Registration?>(null) }
    SideEffect {
        if (hasTabs) lastVisibleRegistration.value = registration
    }
    Box(Modifier.fillMaxSize()
        .offset { IntOffset(0, if (top) 0 else bottomOffsetPx().roundToInt() - imeLiftPx()) }
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        // Keep the landscape placement animation independent of route changes.
        AnimatedVisibility(
            visible = !hidden,
            enter = navigationEnter(top),
            exit = navigationExit(top),
            modifier = Modifier.align(if (top) Alignment.TopCenter else Alignment.BottomCenter)
                .offset { IntOffset(0, if (top) topPx() else 0) },
        ) {
            AnimatedVisibility(
                visible = hasTabs,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.navigationPresentationInput(interactive && hasTabs && !hidden),
            ) {
                val displayed = if (hasTabs) registration else lastVisibleRegistration.value
                if (top && settings.usesGlassMaterial(GlassArea.Nav)) {
                    UnifiedTopNavigationGlass(settings, navigationSurfaceColor(), backdrop, topPx) {
                        displayed?.body?.invoke()
                    }
                } else {
                    displayed?.body?.invoke()
                }
            }
        }
    }
}

private fun navigationEnter(top: Boolean): EnterTransition =
    if (top) expandVertically(tween(LANDSCAPE_BARS_ANIMATION_MS, easing = FastOutSlowInEasing), clip = false) + fadeIn()
        else slideInVertically(tween(LANDSCAPE_BARS_ANIMATION_MS, easing = FastOutSlowInEasing)) { it } + fadeIn()

private fun navigationExit(top: Boolean): ExitTransition =
    if (top) shrinkVertically(tween(LANDSCAPE_BARS_ANIMATION_MS, easing = FastOutSlowInEasing), clip = false) + fadeOut()
        else slideOutVertically(tween(LANDSCAPE_BARS_ANIMATION_MS, easing = FastOutSlowInEasing)) { it } + fadeOut()

/** Preserve page-local owners while presenting its controls at the stable navigation root. */
@Composable
internal fun RegisterDockNavigation(
    pageKey: String?,
    buttonCount: Int,
    visible: Boolean,
    body: @Composable () -> Unit,
) {
    val state = LocalFloatingDock.current?.state
    val owner = remember { Any() }
    val context = rememberUpdatedState(currentCompositionLocalContext)
    val latestBody = rememberUpdatedState(body)
    val presentation: @Composable () -> Unit = remember(owner) {
        { CompositionLocalProvider(context.value) { latestBody.value() } }
    }
    SideEffect {
        if (pageKey != null) state?.register(pageKey, owner, buttonCount, visible, presentation)
    }
    DisposableEffect(state, pageKey, owner) {
        onDispose { if (pageKey != null) state?.unregister(pageKey, owner) }
    }
}
