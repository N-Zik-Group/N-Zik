package app.n_zik.android.design.sliders

import androidx.compose.runtime.State
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.feature.player.components.timeline.PlayerSeekGlassThumb
import app.n_zik.android.feature.player.components.timeline.PlayerSeekOpticalThumb
import app.n_zik.android.feature.player.components.timeline.playerSeekTrack

@Composable
fun SeekBar(
    value: Long,
    minimumValue: Long,
    maximumValue: Long,
    onDragStart: (Long) -> Unit,
    onDrag: (Long) -> Unit,
    onDragEnd: () -> Unit,
    color: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    barHeight: Dp = 3.dp,
    scrubberColor: Color = color,
    scrubberRadius: Dp = 6.dp,
    shape: Shape = RectangleShape,
    drawSteps: Boolean = false,
    glassThumb: PlayerSeekGlassThumb? = null,
    onPressCancel: () -> Unit = {},
) {
    val visualFraction = glassThumb?.motion?.value
        ?: ((value.toFloat() - minimumValue) / (maximumValue - minimumValue))
    val isDragging = remember {
        MutableTransitionState(false)
    }

    val seekSize = rememberSeekSize(isDragging, scrubberRadius, barHeight)
    val currentBarHeight by seekSize.height
    val currentScrubberRadius by seekSize.radius

    Box(
        modifier = modifier
            .seekGestures(minimumValue, maximumValue, isDragging, onDragStart, onDrag, onDragEnd, onPressCancel)
            .padding(horizontal = scrubberRadius)
            .height(scrubberRadius)
    ) {

        Box(Modifier.align(Alignment.Center).playerSeekTrack(glassThumb)
            .seekMarkers(
                value, minimumValue, maximumValue, visualFraction,
                scrubberColor, currentScrubberRadius, if (drawSteps) scrubberRadius else null
            )
        ) {
        Spacer(
            modifier = Modifier
                .height(currentBarHeight)
                .fillMaxWidth()
                .background(color = backgroundColor, shape = shape)
                .align(Alignment.Center)
        )

        Spacer(
            modifier = Modifier
                .height(currentBarHeight)
                .fillMaxWidth(visualFraction)
                .background(color = color, shape = shape)
                .align(Alignment.CenterStart)
                .then(if (glassThumb != null) Modifier.testTag("player.seek.visualTrack") else Modifier)
        )
        }
        PlayerSeekOpticalThumb(glassThumb,
            (value.toFloat() - minimumValue) / (maximumValue - minimumValue))
    }
}

@Composable
fun SeekBarThin(
    value: Long,
    minimumValue: Long,
    maximumValue: Long,
    onDragStart: (Long) -> Unit,
    onDrag: (Long) -> Unit,
    onDragEnd: () -> Unit,
    color: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    barHeight: Dp = 4.dp,
    scrubberColor: Color = color,
    scrubberRadius: Dp = 6.dp,
    shape: Shape = RectangleShape,
    drawSteps: Boolean = false,
    glassThumb: PlayerSeekGlassThumb? = null,
    onPressCancel: () -> Unit = {},
) {
    val visualFraction = glassThumb?.motion?.value
        ?: ((value.toFloat() - minimumValue) / (maximumValue - minimumValue))
    val isDragging = remember {
        MutableTransitionState(false)
    }


    Box(
        modifier = modifier
            .seekGestures(minimumValue, maximumValue, isDragging, onDragStart, onDrag, onDragEnd, onPressCancel)
            .padding(horizontal = scrubberRadius)
            .seekMarkers(
                value, minimumValue, maximumValue, visualFraction,
                scrubberColor, null, if (drawSteps) scrubberRadius else null
            )
            .height(scrubberRadius)
    ) {

        Box(Modifier.align(Alignment.Center).playerSeekTrack(glassThumb)) {
        Spacer(
            modifier = Modifier
                .height(barHeight)
                .fillMaxWidth()
                .background(color = backgroundColor, shape = shape)
                .align(Alignment.Center)
        )

        Spacer(
            modifier = Modifier
                .height(barHeight)
                .fillMaxWidth(visualFraction)
                .background(color = color, shape = shape)
                .align(Alignment.CenterStart)
        )
        }
        PlayerSeekOpticalThumb(glassThumb,
            (value.toFloat() - minimumValue) / (maximumValue - minimumValue))
    }
}

/** The thin timeline draws only steps, while the colored timeline draws only the thumb. */
internal fun Modifier.seekMarkers(
    value: Long,
    minimum: Long,
    maximum: Long,
    fraction: Float,
    color: Color,
    thumbRadius: Dp?,
    stepDiameter: Dp?,
): Modifier = drawWithContent {
    drawContent()
    if (thumbRadius != null) {
        val x = if (maximum < minimum) 0f else fraction * size.width
        drawCircle(color, thumbRadius.toPx(), center.copy(x = x))
    }
    if (stepDiameter != null) {
        val radius = stepDiameter.toPx() / 2
        for (i in value + 1..maximum) {
            val x = (i.toFloat() - minimum) / (maximum - minimum) * size.width
            drawCircle(color, radius, center.copy(x = x))
        }
    }
}

internal class SeekSize(val height: State<Dp>, val radius: State<Dp>)

@Composable
internal fun rememberSeekSize(
    isDragging: MutableTransitionState<Boolean>,
    scrubberRadius: Dp,
    barHeight: Dp,
): SeekSize {
    val transition = rememberTransition(transitionState = isDragging, label = null)

    val currentBarHeight = transition.animateDp(label = "") { if (it) scrubberRadius else barHeight }
    val currentScrubberRadius = transition.animateDp(label = "") { if (it) 0.dp else scrubberRadius }
    return remember(currentBarHeight, currentScrubberRadius) {
        SeekSize(currentBarHeight, currentScrubberRadius)
    }
}
