package app.n_zik.android.feature.rewind.screen.slides

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.feature.rewind.screen.data.CalendarDayStat
import app.n_zik.android.feature.rewind.screen.data.MonthlyStat
import app.n_zik.android.feature.rewind.screen.data.RewindPeriod
import app.n_zik.android.feature.rewind.screen.data.emptyRewindData

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h900dp")
class RewindPeriodChartTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `only the first positive maximum is highlighted`() {
        assertEquals(-1, emptyList<MonthlyStat>().rewindPeakIndex { it.minutes })
        assertEquals(-1, listOf(0L, 0L).rewindPeakIndex { it })
        val days = listOf(CalendarDayStat(1, 0, 0), CalendarDayStat(2, 20, 1), CalendarDayStat(3, 20, 1))
        assertEquals(1, days.rewindPeakIndex { it.minutes })
        val repeated = MonthlyStat("2026", 12, 1)
        assertEquals(0, listOf(repeated, repeated).rewindPeakIndex { it.minutes })
    }

    @Test
    fun `the chart grows by 45 dp at the compact height boundary`() {
        val height = mutableStateOf(699.dp)
        var labelTop = Float.NaN
        compose.setContent {
            CompositionLocalProvider(
                LocalGlassPreviewSettings provides GlassSettings(enabled = false),
                LocalRewindActive provides false,
            ) {
                Box(Modifier.height(height.value)) {
                    RewindPeriodChartLayout(
                        active = false,
                        onSlide = Color.White,
                        kicker = { "Period" },
                        heading = R.string.rewind_days_heading,
                        subtitle = { "Summary" },
                        drawBars = {},
                        labels = {
                            Spacer(Modifier.fillMaxWidth().height(8.dp).onGloballyPositioned {
                                labelTop = it.positionInParent().y
                            })
                        },
                        metrics = {},
                    )
                }
            }
        }
        val compactTop = compose.runOnIdle { labelTop }
        compose.runOnIdle { height.value = 700.dp }
        compose.runOnIdle {
            assertEquals(with(compose.density) { 45.dp.toPx() }, labelTop - compactTop, 1f)
        }
    }

    @Test
    fun `period cards keep distinct buckets and peak labels`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        val days = emptyRewindData(RewindPeriod.Month(2024, 2)).copy(
            calendarDayStats = listOf(CalendarDayStat(3, 54, 2))
        )
        val months = emptyRewindData(RewindPeriod.Year(2024)).copy(
            monthlyStats = List(12) { MonthlyStat("April", 0, 0) } + MonthlyStat("Extra", 98, 1)
        )
        val years = emptyRewindData(RewindPeriod.Global).copy(monthlyStats = listOf(MonthlyStat("2026", 93, 1)))
        val page = mutableStateOf(0)
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalGlassPreviewSettings provides GlassSettings(enabled = false),
                LocalRewindActive provides false,
            ) {
                when (page.value) {
                    0 -> RewindDaysCard(days, 0, 3, true, {})
                    1 -> RewindMonthlyCard(months, 1, 3, true, {})
                    else -> RewindYearsCard(years, 2, 3, true, {})
                }
            }
        }
        compose.onNodeWithText("29", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("30", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.rewind_days_peak_sub, 3), useUnmergedTree = true)
            .assertExists()
        compose.runOnIdle { page.value = 1 }
        compose.onNodeWithText(app.getString(R.string.rewind_monthly_default_sub), useUnmergedTree = true)
            .assertExists()
        compose.onNodeWithText("E", useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle { page.value = 2 }
        compose.onNodeWithText("26", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("2026", useUnmergedTree = true).assertExists()
        compose.onNodeWithText(app.getString(R.string.rewind_years_peak_sub, "2026"), useUnmergedTree = true)
            .assertExists()
    }
}
