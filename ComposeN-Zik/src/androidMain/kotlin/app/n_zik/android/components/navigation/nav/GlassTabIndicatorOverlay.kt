package app.n_zik.android.components.navigation.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

internal val LocalGlassTabIndicatorOverlay = staticCompositionLocalOf<GlassTabIndicatorOverlay?> { null }

internal class GlassTabIndicatorOverlay {
    var drawIndicator by mutableStateOf<(DrawScope.(LayoutCoordinates) -> Unit)?>(null)
}

@Composable
internal fun Modifier.drawGlassTabIndicatorOverlay(overlay: GlassTabIndicatorOverlay): Modifier {
    var host by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return onGloballyPositioned { host = it }.drawWithContent {
        drawContent()
        val coordinates = host?.takeIf { it.isAttached } ?: return@drawWithContent
        overlay.drawIndicator?.invoke(this, coordinates)
    }
}

/** Replay only the animated indicator above the viewport and panel masks. */
@Composable
internal fun Modifier.glassTabIndicatorOverflow(
    overlay: GlassTabIndicatorOverlay?,
    active: () -> Boolean,
): Modifier {
    if (overlay == null) return this
    val isActive by rememberUpdatedState(active)
    val layer = rememberGraphicsLayer()
    var source by remember { mutableStateOf<LayoutCoordinates?>(null) }
    DisposableEffect(overlay, layer) {
        val draw: DrawScope.(LayoutCoordinates) -> Unit = draw@ { host ->
            val coordinates = source?.takeIf { it.isAttached } ?: return@draw
            if (!isActive() || layer.size == IntSize.Zero) return@draw
            val origin = host.localPositionOf(coordinates, androidx.compose.ui.geometry.Offset.Zero)
            val outset = 24.dp.roundToPx()
            translate(origin.x - outset, origin.y - outset) { drawLayer(layer) }
        }
        overlay.drawIndicator = draw
        onDispose { if (overlay.drawIndicator === draw) overlay.drawIndicator = null }
    }
    return onGloballyPositioned { source = it }.drawWithContent {
        if (isActive()) {
            val outset = 24.dp.roundToPx()
            val layerSize = IntSize(size.width.toInt() + 2 * outset, size.height.toInt() + 2 * outset)
            layer.record(layerSize) {
                translate(outset.toFloat(), outset.toFloat()) { this@drawWithContent.drawContent() }
            }
        } else drawContent()
    }
}
