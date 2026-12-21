package app.n_zik.android.design.glass.material.systembars

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.mode
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.policy.topBarOwnsStatus
import app.n_zik.android.app.navigation.nav.bottomNavigationBarShape
import app.n_zik.android.app.navigation.nav.sideNavigationBarShape
import app.n_zik.android.app.navigation.nav.topNavigationBarShape
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.indicators.GlassScreenEdge
import app.n_zik.android.design.glass.material.indicators.extendGlassPastScreenEdge
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour

@Immutable
internal data class GlassSystemBar(val edge: GlassScreenEdge, val thickness: Int, val mode: GlassAreaMode)

internal fun glassSystemBarInsets(
    settings: GlassSettings,
    fullscreen: Boolean,
    status: Int,
    bottom: Int,
    left: Int,
    right: Int,
    ime: Int,
    playerOrQueueVisible: Boolean = false,
): List<GlassSystemBar> {
    if (!settings.enabled || fullscreen || playerOrQueueVisible) return emptyList()
    val topMode = settings.mode(GlassArea.SystemStatusBar)
    val navMode = settings.mode(GlassArea.SystemNavigationBar)
    return buildList {
        if (!settings.topBarOwnsStatus() && topMode != GlassAreaMode.Disabled && status > 0) {
            add(GlassSystemBar(GlassScreenEdge.Top, status, topMode))
        }
        if (navMode != GlassAreaMode.Disabled) {
            if (bottom > 0 && ime == 0) add(GlassSystemBar(GlassScreenEdge.Bottom, bottom, navMode))
            if (left > 0) add(GlassSystemBar(GlassScreenEdge.Left, left, navMode))
            if (right > 0) add(GlassSystemBar(GlassScreenEdge.Right, right, navMode))
        }
    }
}

@Composable
internal fun visibleGlassSystemBars(
    settings: GlassSettings,
    fullscreen: Boolean,
    overlayActive: Boolean,
): List<GlassSystemBar> {
    if (!settings.enabled || fullscreen || overlayActive) return emptyList()
    if ((settings.topBarOwnsStatus() || settings.mode(GlassArea.SystemStatusBar) == GlassAreaMode.Disabled) &&
        settings.mode(GlassArea.SystemNavigationBar) == GlassAreaMode.Disabled
    ) return emptyList()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val status = WindowInsets.statusBars
    val nav = WindowInsets.navigationBars
    val ime = WindowInsets.ime
    val bars by remember(settings, density, direction, status, nav, ime, overlayActive) {
        derivedStateOf {
            glassSystemBarInsets(
                settings, fullscreen, status.getTop(density), nav.getBottom(density),
                nav.getLeft(density, direction), nav.getRight(density, direction), ime.getBottom(density),
                playerOrQueueVisible = overlayActive,
            )
        }
    }
    return bars
}

internal fun List<GlassSystemBar>.boundsIn(window: IntSize): List<IntRect> {
    val width = window.width
    val height = window.height
    fun inset(edge: GlassScreenEdge) = firstOrNull { it.edge == edge }?.thickness ?: 0
    val top = inset(GlassScreenEdge.Top).coerceAtMost(height)
    val bottom = (height - inset(GlassScreenEdge.Bottom)).coerceAtLeast(top)
    val left = inset(GlassScreenEdge.Left).coerceAtMost(width)
    val right = (width - inset(GlassScreenEdge.Right)).coerceAtLeast(left)
    return map {
        when (it.edge) {
            GlassScreenEdge.Top -> IntRect(0, 0, width, top)
            GlassScreenEdge.Bottom -> IntRect(0, bottom, width, height)
            GlassScreenEdge.Left -> IntRect(0, top, left, bottom)
            GlassScreenEdge.Right -> IntRect(right, top, width, bottom)
        }
    }
}

/** Both exposed edges use the header's film, optics and contour. */
@Composable
internal fun Modifier.glassBannerSurface(
    settings: GlassSettings,
    area: GlassArea,
    shape: Shape,
    backdrop: Backdrop?,
    filmColor: Color,
    contourOnly: Boolean,
): Modifier = if (contourOnly) glassAreaContour(settings, area, shape) else glassMaterial(
    settings = settings.forArea(area),
    shape = shape,
    ownBackdrop = backdrop,
    filmColor = filmColor,
    drawShadow = false,
)

@Composable
internal fun GlassSystemBars(
    bars: List<GlassSystemBar>,
    settings: GlassSettings,
    host: GlassMenuHostState,
    opacity: () -> Float = { 1f },
) {
    // Stay below the modal host so its dimming covers the complete scene exactly once.
    val backdrop = host.sceneBackdrop
    val corners = uiRoundnessShape()
    val direction = LocalLayoutDirection.current
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            for ((edge, _, mode) in bars) {
                val area = if (edge == GlassScreenEdge.Top) GlassArea.SystemStatusBar else GlassArea.SystemNavigationBar
                val shape = when (edge) {
                    GlassScreenEdge.Top -> topNavigationBarShape(corners)
                    GlassScreenEdge.Bottom -> bottomNavigationBarShape(corners)
                    GlassScreenEdge.Left, GlassScreenEdge.Right ->
                        sideNavigationBarShape(corners, edge == GlassScreenEdge.Right, direction)
                }
                Box(Modifier.graphicsLayer { alpha = opacity() }
                    .extendGlassPastScreenEdge(edge).glassBannerSurface(
                    settings, area, shape, backdrop, colorPalette().background0, contourOnly = !mode.hasMaterial,
                ))
            }
        },
    ) { children, constraints ->
        val window = IntSize(constraints.maxWidth, constraints.maxHeight)
        val bounds = bars.boundsIn(window)
        val panes = children.mapIndexed { index, child ->
            val rect = bounds[index]
            child.measure(Constraints.fixed(rect.width, rect.height))
        }
        layout(window.width, window.height) {
            panes.forEachIndexed { index, pane -> pane.place(bounds[index].left, bounds[index].top) }
        }
    }
}
