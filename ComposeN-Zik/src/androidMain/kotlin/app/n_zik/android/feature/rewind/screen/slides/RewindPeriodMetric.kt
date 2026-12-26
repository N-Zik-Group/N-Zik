package app.n_zik.android.feature.rewind.screen.slides

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun rememberPeriodChart(active: Boolean): Animatable<Float, androidx.compose.animation.core.AnimationVector1D> {
    val chart = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (!active) {
            chart.snapTo(0f)
        } else {
            rewindRevealDelay(420)
            rewindDriveTo(chart, 1f, tween(1_650, easing = FastOutSlowInEasing))
        }
    }
    return chart
}

@Composable
internal fun RewindPeriodMetric(
    label: String,
    value: String,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier
) {
    val textScale = LocalRewindTextScale.current
    Column(
        modifier = modifier
            .rewindCardBackground(background, RoundedCornerShape(9.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = value,
            color = foreground,
            fontSize = textScale.size(19.sp),
            lineHeight = textScale.size(20.sp),
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.rewindMarqueeOnly()
        )
        Text(
            text = label,
            color = foreground.copy(alpha = 0.62f),
            fontSize = textScale.size(8.sp),
            fontWeight = FontWeight.Black,
            letterSpacing = textScale.letterSpacing(0.7.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
