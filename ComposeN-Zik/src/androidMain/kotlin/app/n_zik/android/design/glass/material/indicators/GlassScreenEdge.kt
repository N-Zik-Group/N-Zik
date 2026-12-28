package app.n_zik.android.design.glass.material.indicators

import kotlin.math.ceil
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout

import app.n_zik.android.design.glass.material.GlassRimWidth

internal enum class GlassScreenEdge { Top, Bottom, Left, Right }

/** Move only the material rim outside the window; the reported surface bounds stay unchanged. */
internal fun Modifier.extendGlassPastScreenEdge(edge: GlassScreenEdge): Modifier = layout { measurable, constraints ->
    val vertical = edge == GlassScreenEdge.Top || edge == GlassScreenEdge.Bottom
    val bounded = if (vertical) constraints.hasBoundedHeight else constraints.hasBoundedWidth
    if (!bounded) {
        val child = measurable.measure(constraints)
        layout(child.width, child.height) { child.place(0, 0) }
    } else {
        // Include the highlight's stroke and soft halo, using the renderer's own rim width.
        val bleed = ceil(GlassRimWidth.toPx() * 3f).toInt()
        val horizontalBleed = if (vertical) 0 else bleed
        val verticalBleed = if (vertical) bleed else 0
        val child = measurable.measure(constraints.copy(
            minWidth = constraints.minWidth + horizontalBleed,
            maxWidth = constraints.maxWidth + horizontalBleed,
            minHeight = constraints.minHeight + verticalBleed,
            maxHeight = constraints.maxHeight + verticalBleed,
        ))
        layout((child.width - horizontalBleed).coerceAtLeast(0),
            (child.height - verticalBleed).coerceAtLeast(0)) {
            child.place(if (edge == GlassScreenEdge.Left) -bleed else 0,
                if (edge == GlassScreenEdge.Top) -bleed else 0)
        }
    }
}
