package app.n_zik.android.utils

import app.n_zik.android.core.profiles.RelativeTime
import app.n_zik.android.core.profiles.RelativeUnit
import app.n_zik.android.core.profiles.relativeTime

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ProfileRelativeTimeTest {
    private val now = 1_000_000_000_000L

    @Test
    fun lessThanAMinuteAgoIsJustNow() {
        assertEquals(RelativeUnit.JustNow, relativeTime(now - 0, now).unit)
        assertEquals(RelativeUnit.JustNow, relativeTime(now - 59_999L, now).unit)
    }

    @Test
    fun aMinuteAgoIsOneMinute() {
        assertEquals(RelativeTime(RelativeUnit.Minutes, 1), relativeTime(now - 60_000L, now))
    }

    @Test
    fun theMinuteBucketStopsJustBeforeAnHour() {
        assertEquals(RelativeTime(RelativeUnit.Minutes, 59), relativeTime(now - 3_599_999L, now))
    }

    @Test
    fun theHourBucketStopsJustBeforeADay() {
        assertEquals(RelativeTime(RelativeUnit.Hours, 23), relativeTime(now - 86_399_999L, now))
    }

    @Test
    fun theDayBucketCountsWholeDays() {
        assertEquals(RelativeTime(RelativeUnit.Days, 6), relativeTime(now - 604_799_999L, now))
    }

    @Test
    fun theWeekBucketCountsWholeWeeks() {
        assertEquals(RelativeTime(RelativeUnit.Weeks, 4), relativeTime(now - 2_591_999_999L, now))
    }

    @Test
    fun theMonthBucketCountsThirtyDayMonths() {
        assertEquals(RelativeTime(RelativeUnit.Months, 12), relativeTime(now - 31_535_999_999L, now))
    }

    @Test
    fun olderThanAYearShowsThePlainDate() {
        val millis = now - 400L * 86_400_000L
        assertEquals(RelativeTime(RelativeUnit.Date, millis), relativeTime(millis, now))
    }

    @Test
    fun aNegativeDeltaIsClampedToJustNow() {
        // Clock skew: the "last used" timestamp is in the future
        assertEquals(RelativeTime(RelativeUnit.JustNow, 0), relativeTime(now + 5_000L, now))
    }
}
