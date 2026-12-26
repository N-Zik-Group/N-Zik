package app.n_zik.android.feature.rewind.screen.slides.finale

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path

import app.n_zik.android.feature.rewind.screen.slides.rewindColors

@Composable
internal fun RewindFinaleBackground() {
    Canvas(Modifier.fillMaxSize()) {
        val purpleShape = Path().apply {
            moveTo(size.width * 0.62f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height * 0.38f)
            lineTo(size.width * 0.82f, size.height * 0.30f)
            close()
        }
        drawPath(purpleShape, rewindColors.value.purple)
        val pinkShape = Path().apply {
            moveTo(0f, size.height * 0.70f)
            lineTo(size.width * 0.34f, size.height * 0.76f)
            lineTo(size.width * 0.52f, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(pinkShape, rewindColors.value.pink)
        drawCircle(
            color = rewindColors.value.lime,
            radius = size.width * 0.12f,
            center = Offset(size.width * 0.90f, size.height * 0.60f)
        )
        drawCircle(
            color = rewindColors.value.orange,
            radius = size.width * 0.055f,
            center = Offset(size.width * 0.12f, size.height * 0.18f)
        )
    }
}
