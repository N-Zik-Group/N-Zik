package app.n_zik.android.app.navigation.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.material.indicators.GlassScreenEdge
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.material.indicators.extendGlassPastScreenEdge
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.navigationSurfaceColor
import app.n_zik.android.design.styling.uiRoundnessShape

/** One side-panel silhouette for full navigation and header-only rails, with or without Glass. */
@Composable
internal fun SideNavigationSurface(
    settings: GlassSettings,
    modifier: Modifier = Modifier,
    surfaceBackdrop: LayerBackdrop? = null,
) {
    val right = NavigationBarPosition.Right.isCurrent()
    val shape = sideNavigationBarShape(uiRoundnessShape(), right, LocalLayoutDirection.current)
    val film = navigationSurfaceColor()
    val density = LocalDensity.current
    val safeInsets = WindowInsets.safeDrawing
    val edgeInset = if (right) safeInsets.getRight(density, LayoutDirection.Ltr)
        else safeInsets.getLeft(density, LayoutDirection.Ltr)
    val surface = if (settings.usesGlassMaterial(GlassArea.Nav)) {
        modifier.then(if (edgeInset == 0) Modifier.extendGlassPastScreenEdge(
            if (right) GlassScreenEdge.Right else GlassScreenEdge.Left
        ) else Modifier)
            .then(if (surfaceBackdrop != null) Modifier.layerBackdrop(surfaceBackdrop) else Modifier)
            .glassMaterial(settings.forArea(GlassArea.Nav), shape, filmColor = film).clip(shape)
    } else modifier
        .then(if (surfaceBackdrop != null) Modifier.layerBackdrop(surfaceBackdrop) else Modifier)
        .clip(shape).background(film).glassAreaContour(settings, GlassArea.Nav, shape)
    Box(surface)
}
