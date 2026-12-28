package app.n_zik.android.feature.rewind.screen.slides

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun rememberPeriodChart(active: Boolean): Animatable<Float, AnimationVector1D> {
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

// Only the first positive peak is highlighted, including when several entries are equal.
internal inline fun <T> List<T>.rewindPeakIndex(minutes: (T) -> Long): Int {
    val peak = maxOfOrNull(minutes)?.takeIf { it > 0 } ?: return -1
    return indexOfFirst { minutes(it) == peak }
}

@Composable
internal fun RewindPeriodChartLayout(
    active: Boolean,
    onSlide: Color,
    kicker: @Composable () -> String,
    @StringRes heading: Int,
    subtitle: @Composable () -> String,
    drawBars: DrawScope.() -> Unit,
    labels: @Composable () -> Unit,
    metrics: @Composable RowScope.() -> Unit,
) {
    val textScale = LocalRewindTextScale.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 700.dp
        val chartHeight = if (compact) 205.dp else 250.dp
        Column(modifier = Modifier.fillMaxSize()) {
            RewindReveal(active, 40, direction = RewindRevealDirection.Left) {
                RewindKicker(kicker(), rewindColors.value.lime)
            }
            Spacer(Modifier.height(11.dp))
            RewindReveal(active, 110, direction = RewindRevealDirection.Left) {
                RewindAdaptiveTitle(
                    text = stringResource(heading),
                    color = onSlide,
                    fontSize = textScale.size(if (compact) 35.sp else 41.sp),
                    lineHeight = textScale.size(if (compact) 33.sp else 38.sp),
                    letterSpacing = textScale.letterSpacing((-1.9).sp),
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(Modifier.height(8.dp))
            RewindReveal(active, 210) {
                Text(
                    text = subtitle(),
                    color = onSlide,
                    fontSize = textScale.size(11.sp),
                    fontWeight = FontWeight.Black,
                    letterSpacing = textScale.letterSpacing(0.7.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.rewindMarqueeOnly()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .rewindCardBackground(rewindColors.value.ink, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    Canvas(
                        modifier = Modifier.fillMaxWidth().height(chartHeight),
                        onDraw = drawBars,
                    )
                    Spacer(Modifier.height(8.dp))
                    labels()
                }
            }
            RewindReveal(active, 1_250) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    content = metrics,
                )
            }
        }
    }
}

@Composable
internal fun RowScope.RewindPeakMetrics(
    @StringRes periodLabel: Int,
    periodValue: String?,
    @StringRes minutesLabel: Int,
    minutes: Long?,
) {
    RewindPeriodMetric(
        label = stringResource(periodLabel),
        value = periodValue ?: "\u2014",
        background = rewindColors.value.purple,
        foreground = rewindColors.value.textOn(rewindColors.value.purple),
        modifier = Modifier.weight(1f)
    )
    RewindPeriodMetric(
        label = stringResource(minutesLabel),
        value = formatRewindNumber(minutes ?: 0L),
        background = rewindColors.value.pink,
        foreground = rewindColors.value.textOn(rewindColors.value.pink),
        modifier = Modifier.weight(1f)
    )
}

@Composable
private fun RewindPeriodMetric(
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
