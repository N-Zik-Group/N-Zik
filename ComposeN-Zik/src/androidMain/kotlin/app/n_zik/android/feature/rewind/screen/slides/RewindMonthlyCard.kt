package app.n_zik.android.feature.rewind.screen.slides

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.n_zik.android.R
import app.n_zik.android.feature.rewind.screen.data.RewindData

/** Twelve monthly slots for the annual deck. */
@Composable
fun RewindMonthlyCard(
    data: RewindData,
    page: Int,
    pageCount: Int,
    active: Boolean,
    onNext: () -> Unit,
    onShareSlide: (() -> Unit)? = null
) {
    val textScale = LocalRewindTextScale.current
    val chart = rememberPeriodChart(active)
    val months = data.monthlyStats.take(12)
    val peakIndex = months.rewindPeakIndex { it.minutes }
    val peak = months.getOrNull(peakIndex)
    val onSlide = rewindColors.value.textOn(rewindColors.value.cream)
    RewindStoryShell(
        page = page,
        pageCount = pageCount,
        background = rewindColors.value.cream,
        progressColor = onSlide,
        onNext = onNext,
        onShareSlide = onShareSlide
    ) {
        RewindPeriodChartLayout(
            active = active,
            onSlide = onSlide,
            kicker = { stringResource(R.string.rewind_monthly_kicker, data.periodLabel) },
            heading = R.string.rewind_monthly_heading,
            subtitle = {
                peak?.let { stringResource(R.string.rewind_monthly_peak_sub, it.month.uppercase()) }
                    ?: stringResource(R.string.rewind_monthly_default_sub)
            },
            drawBars = {
                val maxMinutes = months.maxOfOrNull { it.minutes }?.coerceAtLeast(1L) ?: 1L
                val gap = 5.dp.toPx()
                val barWidth = if (months.isEmpty()) size.width else (size.width - gap * 11f) / 12f
                months.forEachIndexed { index, month ->
                    val local = ((chart.value * 1.55f) - index * 0.05f).coerceIn(0f, 1f)
                    val ratio = month.minutes.toFloat() / maxMinutes.toFloat()
                    val barHeight = size.height * ratio * local
                    val x = index * (barWidth + gap)
                    drawRoundRect(
                        color = when {
                            index == peakIndex -> rewindColors.value.lime
                            index % 3 == 0 -> rewindColors.value.purple
                            index % 3 == 1 -> rewindColors.value.pink
                            else -> rewindColors.value.orange
                        },
                        topLeft = Offset(x, size.height - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                }
            },
            labels = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    months.forEachIndexed { index, month ->
                        Text(
                            text = month.month.take(1).uppercase(),
                            color = if (index == peakIndex) rewindColors.value.lime else rewindColors.value.cream.copy(alpha = 0.50f),
                            fontSize = textScale.size(8.sp),
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            metrics = {
                RewindPeakMetrics(
                    periodLabel = R.string.rewind_monthly_peak_month,
                    periodValue = peak?.month?.uppercase(),
                    minutesLabel = R.string.rewind_monthly_peak_minutes,
                    minutes = peak?.minutes,
                )
            },
        )
    }
}
