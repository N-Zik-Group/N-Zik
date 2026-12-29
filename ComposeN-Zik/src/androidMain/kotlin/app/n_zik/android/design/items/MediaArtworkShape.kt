package app.n_zik.android.design.items

import kotlin.math.roundToInt

import androidx.compose.foundation.Indication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified

import app.n_zik.android.design.feedback.HorizontallyInsetShape
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.uiRoundnessShape

/** Cards keep a square at the measured width. Videos provide a separate height. */
internal data class MediaArtwork(
    val shape: Shape,
    val width: Dp,
    val card: Boolean,
    val height: Dp = if (card) Dp.Unspecified else width,
    val side: Dp = 16.dp,
    val centered: Boolean = false,
) {
    fun bounds(size: Size, direction: LayoutDirection, density: Density): Rect = with(density) {
        val padding = side.roundToPx().toFloat()
        val top = Dimensions.itemsVerticalPadding.roundToPx().toFloat()
        val availableWidth = (size.width - 2 * padding).coerceAtLeast(0f)
        val availableHeight = (size.height - 2 * top).coerceAtLeast(0f)
        val maxWidth = if (height.isSpecified) availableWidth else minOf(availableWidth, availableHeight)
        val w = if (width.isSpecified) minOf(maxWidth, width.roundToPx().toFloat()) else maxWidth
        val h = if (height.isSpecified) minOf(availableHeight, height.roundToPx().toFloat()) else w
        val x = when {
            centered -> ((size.width - w) / 2f).roundToInt().toFloat()
            direction == LayoutDirection.Rtl -> size.width - padding - w
            else -> padding
        }
        val y = if (card) top else ((size.height - h) / 2f).roundToInt().toFloat()
        Rect(Offset(x, y), Size(w, h))
    }
}

/** Keep the artwork in item coordinates even when the feedback background has a gutter. */
internal data class MediaArtworkShape(val background: Shape, val artwork: MediaArtwork) : Shape {
    // The indication requests an outline on each draw. Keep just the last measurement of this shape.
    private var previous: Measurement? = null

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val last = previous
        if (last != null && last.size == size && last.direction == layoutDirection &&
            last.density == density.density && last.fontScale == density.fontScale
        ) return last.outline
        val outline = measure(size, layoutDirection, density)
        previous = Measurement(size, layoutDirection, density.density, density.fontScale, outline)
        return outline
    }

    private fun measure(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val surface = background.createOutline(size, layoutDirection, density)
        val bounds = artwork.bounds(size, layoutDirection, density)
        if (bounds.isEmpty || surface is Outline.Rectangle) return surface
        if (surface is Outline.Rounded && surface.roundRect.covers(bounds)) return surface
        val body = Path().apply { addOutline(surface) }
        val cover = Path().apply {
            addOutline(artwork.shape.createOutline(bounds.size, layoutDirection, density))
            translate(bounds.topLeft)
        }
        return Outline.Generic(Path.combine(PathOperation.Union, body, cover))
    }

    private fun RoundRect.covers(bounds: Rect) =
        contains(bounds.topLeft) && contains(bounds.topRight) &&
            contains(bounds.bottomLeft) && contains(bounds.bottomRight)

    private data class Measurement(
        val size: Size,
        val direction: LayoutDirection,
        val density: Float,
        val fontScale: Float,
        val outline: Outline,
    )
}

internal fun Shape.withMediaArtwork(artwork: MediaArtwork?): Shape =
    if (artwork == null) this else MediaArtworkShape(this, artwork)

@Composable
internal fun mediaPressIndication(background: Shape, artwork: MediaArtwork?): Indication =
    shapedPressIndication(HorizontallyInsetShape(background).withMediaArtwork(artwork))

internal val LocalMediaItemShape = compositionLocalOf<Shape?> { null }

/** Resolve the owning item's clip at the caller's original position in the modifier chain. */
internal fun Modifier.clipMediaItem(): Modifier = composed {
    clip(LocalMediaItemShape.current ?: uiRoundnessShape())
}
