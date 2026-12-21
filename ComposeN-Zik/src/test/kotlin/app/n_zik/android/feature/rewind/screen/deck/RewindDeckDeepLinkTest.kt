package app.n_zik.android.feature.rewind.screen.deck

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.intents.entry.consumeRewindDeckExtras
import app.n_zik.android.app.intents.entry.consumeRewindPlaylistExtras
import app.n_zik.android.app.intents.entry.rewindDeckRoute
import app.n_zik.android.app.intents.entry.rewindDeckTargetFromIntent
import app.n_zik.android.app.intents.entry.rewindDeckTargetMarker
import app.n_zik.android.feature.rewind.screen.RewindReminderWorker

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RewindDeckDeepLinkTest {
    private fun intentWith(year: Int, month: Int): Intent =
        Intent().apply {
            putExtra(RewindReminderWorker.EXTRA_DECK_YEAR, year)
            putExtra(RewindReminderWorker.EXTRA_DECK_MONTH, month)
        }

    private fun yearlyIntentWith(year: Int): Intent =
        Intent().apply {
            putExtra(RewindReminderWorker.EXTRA_DECK_YEAR, year)
        }

    @Test
    fun validFinishedMonthYieldsThePair() {
        assertEquals(2026 to 7, rewindDeckTargetFromIntent(intentWith(2026, 7)))
    }

    @Test
    fun nullIntentYieldsNull() {
        assertNull(rewindDeckTargetFromIntent(null))
    }

    @Test
    fun missingExtrasYieldNull() {
        assertNull(rewindDeckTargetFromIntent(Intent()))
    }

    @Test
    fun missingYearExtraYieldsNullEvenWithAValidMonth() {
        assertNull(
            rewindDeckTargetFromIntent(
                Intent().apply { putExtra(RewindReminderWorker.EXTRA_DECK_MONTH, 7) }
            )
        )
    }

    @Test
    fun outOfRangeYearOrMonthYieldsNull() {
        assertNull(rewindDeckTargetFromIntent(intentWith(1999, 7)))
        assertNull(rewindDeckTargetFromIntent(intentWith(2101, 7)))
        assertNull(rewindDeckTargetFromIntent(intentWith(2026, 13)))
        assertNull(rewindDeckTargetFromIntent(intentWith(2026, -1)))
    }

    @Test
    fun validYearWithMonthZeroYieldsTheYearlyTarget() {
        assertEquals(
            2026 to 0,
            rewindDeckTargetFromIntent(intentWith(2026, 0))
        )
    }

    @Test
    fun validYearWithoutMonthExtraYieldsTheYearlyTarget() {
        assertEquals(
            2026 to 0,
            rewindDeckTargetFromIntent(yearlyIntentWith(2026))
        )
    }

    @Test
    fun outOfRangeYearWithMonthZeroYieldsNull() {
        assertNull(rewindDeckTargetFromIntent(intentWith(1999, 0)))
        assertNull(rewindDeckTargetFromIntent(intentWith(2101, 0)))
    }

    @Test
    fun tapOnRestoredInstanceStillYieldsTheTarget() {
        assertEquals(2026 to 7, rewindDeckTargetFromIntent(intentWith(2026, 7)))
        assertEquals(2026 to 0, rewindDeckTargetFromIntent(yearlyIntentWith(2026)))
    }

    @Test
    fun yearlyTargetYieldsTheYearOnlyRouteWithoutAMonthArgument() {
        assertEquals("${NavRoutes.rewind.name}?year=2026", rewindDeckRoute(2026, 0))
    }

    @Test
    fun monthlyTargetYieldsTheRouteWithTheMonthArgument() {
        assertEquals("${NavRoutes.rewind.name}?year=2026&month=7", rewindDeckRoute(2026, 7))
    }

    @Test
    fun monthlyIntentReparsesNullAfterConsumption() {
        val intent = intentWith(2026, 9)
        // Pin the before state: the intent decodes BEFORE consumption, so the null after
        // is the consumption's doing - not a parser that was already returning null.
        assertEquals(2026 to 9, rewindDeckTargetFromIntent(intent))
        consumeRewindDeckExtras(intent)
        assertNull(rewindDeckTargetFromIntent(intent))
    }

    @Test
    fun yearlyIntentReparsesNullAfterConsumption() {
        val intent = yearlyIntentWith(2026)
        assertEquals(2026 to 0, rewindDeckTargetFromIntent(intent))
        consumeRewindDeckExtras(intent)
        assertNull(rewindDeckTargetFromIntent(intent))
    }

    @Test
    fun consumptionIsIdempotent() {
        val intent = intentWith(2026, 9)
        assertEquals(2026 to 9, rewindDeckTargetFromIntent(intent))
        consumeRewindDeckExtras(intent)
        consumeRewindDeckExtras(intent)
        assertNull(rewindDeckTargetFromIntent(intent))
    }

    @Test
    fun consumingANullIntentDoesNotThrow() {
        consumeRewindDeckExtras(null)
    }

    @Test
    fun consumptionRemovesOnlyTheDeckExtras() {
        val intent = intentWith(2026, 9).apply { putExtra(Intent.EXTRA_TEXT, "artist - song") }
        consumeRewindDeckExtras(intent)
        assertFalse(intent.hasExtra(RewindReminderWorker.EXTRA_DECK_YEAR))
        assertFalse(intent.hasExtra(RewindReminderWorker.EXTRA_DECK_MONTH))
        assertEquals("artist - song", intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun parserRejectedIntentStillHasItsExtrasConsumed() {
        val intent = intentWith(1999, 7)
        assertNull(rewindDeckTargetFromIntent(intent))
        consumeRewindDeckExtras(intent)
        assertFalse(intent.hasExtra(RewindReminderWorker.EXTRA_DECK_YEAR))
        assertFalse(intent.hasExtra(RewindReminderWorker.EXTRA_DECK_MONTH))
        assertNull(rewindDeckTargetFromIntent(intent))
    }

    @Test
    fun deckTargetMarkerEncodesYearAndMonth() {
        assertEquals(202609, rewindDeckTargetMarker(2026, 9))
        // The yearly sentinel (month 0) is kept as is - it stays distinct from every
        // monthly encoding of the same year (202600 vs 202601..202612).
        assertEquals(202600, rewindDeckTargetMarker(2026, 0))
    }

    @Test
    fun alreadyConsumedMonthlyTargetReparsesNull() {
        val intent = intentWith(2026, 9)
        // Pin the before state: the intent decodes WITHOUT the marker, so the null after
        // is the marker's doing - not a parser that was already returning null.
        assertEquals(2026 to 9, rewindDeckTargetFromIntent(intent))
        assertNull(
            rewindDeckTargetFromIntent(intent, lastConsumedMarker = rewindDeckTargetMarker(2026, 9))
        )
    }

    @Test
    fun alreadyConsumedYearlyTargetReparsesNull() {
        val intent = yearlyIntentWith(2026)
        assertEquals(2026 to 0, rewindDeckTargetFromIntent(intent))
        assertNull(
            rewindDeckTargetFromIntent(intent, lastConsumedMarker = rewindDeckTargetMarker(2026, 0))
        )
    }

    @Test
    fun aSubsequentCycleTargetIsAcceptedDespiteThePreviousCycleMarker() {
        // Last month's task still carries last month's launch intent (its re-send must be
        // rejected); this month's notification must open despite that marker.
        val marker = rewindDeckTargetMarker(2026, 8)
        assertNull(rewindDeckTargetFromIntent(intentWith(2026, 8), lastConsumedMarker = marker))
        assertEquals(2026 to 9, rewindDeckTargetFromIntent(intentWith(2026, 9), lastConsumedMarker = marker))
    }

    @Test
    fun aYearlyTargetIsNotRejectedByAMonthlyMarkerAndViceVersa() {
        // January 1st posts both reminders: each must still open against the other's marker.
        val monthlyMarker = rewindDeckTargetMarker(2026, 12)
        val yearlyMarker = rewindDeckTargetMarker(2026, 0)
        assertEquals(
            2026 to 0,
            rewindDeckTargetFromIntent(yearlyIntentWith(2026), lastConsumedMarker = monthlyMarker)
        )
        assertEquals(
            2026 to 12,
            rewindDeckTargetFromIntent(intentWith(2026, 12), lastConsumedMarker = yearlyMarker)
        )
    }

    @Test
    fun deckAndPlaylistConsumptionAreIndependent() {
        // Each strip removes only its own extras: consuming the deck extras must not drop
        // the playlist deep link, and vice versa.
        val intent = intentWith(2026, 9).apply { putExtra(RewindPlaylists.EXTRA_REWIND_PLAYLIST_ID, 42L) }
        consumeRewindDeckExtras(intent)
        assertTrue(intent.hasExtra(RewindPlaylists.EXTRA_REWIND_PLAYLIST_ID))
        consumeRewindPlaylistExtras(intent)
        assertFalse(intent.hasExtra(RewindReminderWorker.EXTRA_DECK_YEAR))
        assertFalse(intent.hasExtra(RewindReminderWorker.EXTRA_DECK_MONTH))
        assertFalse(intent.hasExtra(RewindPlaylists.EXTRA_REWIND_PLAYLIST_ID))
    }
}
