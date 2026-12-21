package app.n_zik.android.design.glass.backdrop.effects

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.drawLayer

internal inline fun DrawScope.drawWithOpticalLayerOpacity(opticalAlpha: Float, drawLayer: () -> Unit) {
        if (opticalAlpha <= 0f) return
        if (opticalAlpha >= 1f) {
            drawLayer()
            return
        }
        val canvas = drawContext.canvas
        canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { alpha = opticalAlpha })
        try { drawLayer() } finally { canvas.restore() }
}
