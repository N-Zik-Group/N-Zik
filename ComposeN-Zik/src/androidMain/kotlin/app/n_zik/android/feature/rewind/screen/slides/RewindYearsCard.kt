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

/** The global deck stores years in monthlyStats, in ascending order. */
@Composable
fun RewindYearsCard(
    data: RewindData,
    page: Int,
    pageCount: Int,
    active: Boolean,
    onNext: () -> Unit,
    onShareSlide: (() -> Unit)? = null
) {
    val textScale = LocalRewindTextScale.current
    val chart = rememberPeriodChart(active)
    val years = data.monthlyStats
    val peakIndex = years.rewindPeakIndex { it.minutes }
    val peak = years.getOrNull(peakIndex)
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
            kicker = { stringResource(R.string.rewind_years_kicker, data.periodLabel) },
            heading = R.string.rewind_years_heading,
            subtitle = {
                peak?.let { stringResource(R.string.rewind_years_peak_sub, it.month.uppercase()) }
                    ?: stringResource(R.string.rewind_years_default_sub)
            },
            drawBars = {
                val barCount = years.size
                if (barCount > 0) {
                    val maxMinutes = years.maxOf { it.minutes }.coerceAtLeast(1L)
                    val gap = 5.dp.toPx()
                    val barWidth = if (barCount == 1) size.width else (size.width - gap * (barCount - 1)) / barCount
                    years.forEachIndexed { index, year ->
                        val local = ((chart.value * 1.55f) - index * 0.05f).coerceIn(0f, 1f)
                        val ratio = year.minutes.toFloat() / maxMinutes.toFloat()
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
                }
            },
            labels = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    years.forEachIndexed { index, year ->
                        // The last two digits keep the labels readable even on long histories
                        Text(
                            text = year.month.takeLast(2),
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
                    periodLabel = R.string.rewind_years_peak_year,
                    periodValue = peak?.month,
                    minutesLabel = R.string.rewind_monthly_peak_minutes,
                    minutes = peak?.minutes,
                )
            },
        )
    }
}
