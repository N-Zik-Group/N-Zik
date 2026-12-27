package app.n_zik.android.design.sliders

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.feature.player.components.timeline.PlayerSeekGlassThumb
import app.n_zik.android.feature.player.components.timeline.PlayerSeekOpticalThumb
import app.n_zik.android.feature.player.components.timeline.playerSeekTrack
import app.n_zik.android.feature.player.options.PlayerTimelineType

@Composable
fun SeekBarCustom(
    type: PlayerTimelineType,
    value: Long,
    minimumValue: Long,
    maximumValue: Long,
    onDragStart: (Long) -> Unit,
    onDrag: (Long) -> Unit,
    onDragEnd: () -> Unit,
    color: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    barHeight: Dp = 20.dp,
    scrubberColor: Color = color,
    scrubberRadius: Dp = 2.dp,
    shape: Shape = RectangleShape,
    drawSteps: Boolean = false,
    glassThumb: PlayerSeekGlassThumb? = null,
    onPressCancel: () -> Unit = {},
) {
    val visualFraction = glassThumb?.motion?.value
        ?: ((value.toFloat() - minimumValue) / (maximumValue - minimumValue))
    var _barHeight = barHeight
    var _backbarHeight = barHeight
    var _scrubberRadius = scrubberRadius

    when (type) {
        PlayerTimelineType.PinBar -> {
            _barHeight = 15.dp
            _backbarHeight = 3.dp
            _scrubberRadius = 0.dp
        }
        PlayerTimelineType.BodiedBar -> {
            _barHeight = 15.dp
            _backbarHeight = 15.dp
            _scrubberRadius = 0.dp
        }
        else -> {
            _barHeight = 3.dp
            _backbarHeight = 3.dp
            _scrubberRadius = 6.dp
        }
    }



    val isDragging = remember {
        MutableTransitionState(false)
    }

    val transition = rememberTransition(transitionState = isDragging, label = null)

    val currentBarHeight by transition.animateDp(label = "") { if (it) _scrubberRadius else _barHeight }
    val currentScrubberRadius by transition.animateDp(label = "") { if (it) 8.dp else _scrubberRadius }

    Box(
        modifier = modifier
            .seekGestures(minimumValue, maximumValue, isDragging, onDragStart, onDrag, onDragEnd, onPressCancel)
            .padding(horizontal = scrubberRadius)
    ) {

        Box(Modifier.align(Alignment.Center).playerSeekTrack(glassThumb)
            .seekMarkers(
                value, minimumValue, maximumValue, visualFraction,
                scrubberColor, currentScrubberRadius, if (drawSteps) scrubberRadius else null
            )
        ) {
        Spacer(
            modifier = Modifier
                .height(_backbarHeight)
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
        )
        }
        PlayerSeekOpticalThumb(glassThumb,
            (value.toFloat() - minimumValue) / (maximumValue - minimumValue))
    }
}
