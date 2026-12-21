package app.n_zik.android.app.navigation.header

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.material.indicators.GlassScreenEdge
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.material.indicators.extendGlassPastScreenEdge
import app.n_zik.android.design.glass.material.systembars.glassBannerSurface
import app.n_zik.android.app.navigation.nav.topNavigationBarShape
import app.n_zik.android.design.styling.uiRoundnessShape
import kotlin.math.roundToInt

/** The pane records only its material; sibling controls can safely sample that visible surface. */
@Composable
internal fun StandaloneHeaderGlass(
    settings: GlassSettings,
    filmColor: Color,
    pageBackdrop: Backdrop?,
    statusBarTopPx: Float,
    headerHeightPx: Float,
    headerOffsetPx: () -> Float,
    horizontalInsets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
    baseColor: Color = Color.Transparent,
    contourOnly: Boolean = false,
    content: @Composable (Backdrop) -> Unit,
) {
    val surface = rememberLayerBackdrop()
    val shape = topNavigationBarShape(uiRoundnessShape())
    // The optical renderer accepts CornerBasedShape; zero roundness must not fall back to tint.
    val materialShape = if (shape == RectangleShape) RoundedCornerShape(0.dp) else shape
    Layout(content = {
        Box(Modifier.windowInsetsPadding(horizontalInsets).graphicsLayer {
            alpha = headerScrollOpacity(statusBarTopPx, headerHeightPx, headerOffsetPx())
        }.extendGlassPastScreenEdge(GlassScreenEdge.Top)
            .layerBackdrop(surface)
            .background(baseColor, shape)
            .glassBannerSurface(
                settings, GlassArea.TopBar, materialShape, pageBackdrop, filmColor, contourOnly,
            ))
        Box { content(surface) }
    }) { children, constraints ->
        val foreground = children[1].measure(constraints)
        val visibleHeight = appHeaderOverlayTopPx(headerHeightPx, statusBarTopPx, headerOffsetPx())
            .roundToInt().coerceIn(0, foreground.height)
        val pane = children[0].measure(Constraints.fixed(foreground.width, visibleHeight))
        layout(foreground.width, foreground.height) {
            pane.placeRelative(0, 0)
            foreground.placeRelative(0, 0)
        }
    }
}
