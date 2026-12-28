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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.n_zik.android.R
import app.n_zik.android.feature.rewind.screen.data.CalendarDayStat
import app.n_zik.android.feature.rewind.screen.data.RewindData

/** One bar per calendar day in the monthly deck, including days with no plays. */
@Composable
fun RewindDaysCard(
    data: RewindData,
    page: Int,
    pageCount: Int,
    active: Boolean,
    onNext: () -> Unit,
    onShareSlide: (() -> Unit)? = null
) {
    val textScale = LocalRewindTextScale.current
    val chart = rememberPeriodChart(active)
    val days = (1..data.daysInPeriod).map { day ->
        data.calendarDayStats.firstOrNull { stat -> stat.day == day } ?: CalendarDayStat(day, 0L, 0)
    }
    val peakIndex = days.rewindPeakIndex { it.minutes }
    val peak = days.getOrNull(peakIndex)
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
            kicker = { stringResource(R.string.rewind_days_kicker, data.periodLabel) },
            heading = R.string.rewind_days_heading,
            subtitle = {
                peak?.let { stringResource(R.string.rewind_days_peak_sub, it.day) }
                    ?: stringResource(R.string.rewind_days_default_sub)
            },
            drawBars = {
                val gapPx = 2.dp.toPx()
                val maxMinutes = days.maxOfOrNull { it.minutes }?.coerceAtLeast(1L) ?: 1L
                val barWidth =
                    if (days.isEmpty()) size.width
                    else (size.width - gapPx * (days.size - 1f)) / days.size
                // Distribute the reveal over every day in this month.
                val stagger = 0.55f / days.size.coerceAtLeast(1)
                days.forEachIndexed { index, day ->
                    val local = ((chart.value * 1.55f) - index * stagger).coerceIn(0f, 1f)
                    val ratio = day.minutes.toFloat() / maxMinutes.toFloat()
                    val barHeight = size.height * ratio * local
                    val x = index * (barWidth + gapPx)
                    drawRoundRect(
                        color = when {
                            index == peakIndex -> rewindColors.value.lime
                            index % 3 == 0 -> rewindColors.value.purple
                            index % 3 == 1 -> rewindColors.value.pink
                            else -> rewindColors.value.orange
                        },
                        topLeft = Offset(x, size.height - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(2.dp.toPx())
                    )
                }
            },
            labels = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    days.forEachIndexed { index, day ->
                        Text(
                            text = day.day.toString(),
                            color = if (index == peakIndex) rewindColors.value.lime else rewindColors.value.cream.copy(alpha = 0.50f),
                            fontSize = textScale.size(7.sp),
                            fontWeight = FontWeight.Black,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            metrics = {
                RewindPeakMetrics(
                    periodLabel = R.string.rewind_days_peak_day,
                    periodValue = peak?.day?.toString(),
                    minutesLabel = R.string.rewind_days_peak_minutes,
                    minutes = peak?.minutes,
                )
            },
        )
    }
}
