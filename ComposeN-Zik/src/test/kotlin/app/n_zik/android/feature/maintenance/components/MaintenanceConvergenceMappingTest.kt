package app.n_zik.android.feature.maintenance.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

import app.n_zik.android.R
import app.n_zik.android.core.maintenance.MaintenanceConvergenceState
import app.n_zik.android.data.migration.ConvergenceSummary

class MaintenanceConvergenceMappingTest {
    @Test
    fun convergenceStatusResListsEveryNonZeroStateSeparately() {
        val noData = convergenceStatusRes(null)
        assertEquals(listOf(PassStatusPart(R.string.maintenance_no_data)), noData.parts)

        // Cleaned = the copies actually rewritten (the per-reason words stay in the
        // expansion lines)
        val changed = convergenceStatusRes(
            MaintenanceConvergenceState(1L, ConvergenceSummary(3, 0, 0, 0, 0, 0, 0, 0)),
        )
        assertEquals(listOf(PassStatusPart(R.string.maintenance_pass_cleaned, 3)), changed.parts)

        // Found but nothing corrected: the shared skipped state, all per-reason skips
        // combined into one counter — the expansion lines keep the per-reason breakdown
        val skippedMixed = convergenceStatusRes(
            MaintenanceConvergenceState(1L, ConvergenceSummary(0, 1, 0, 0, 0, 1, 0, 0)),
        )
        assertEquals(listOf(PassStatusPart(R.string.maintenance_pass_skipped, 2)), skippedMixed.parts)

        // All seven per-reason skips non-zero: combined into a single counter of 7
        val allSkips = convergenceStatusRes(
            MaintenanceConvergenceState(1L, ConvergenceSummary(0, 1, 1, 1, 1, 1, 1, 1)),
        )
        assertEquals(listOf(PassStatusPart(R.string.maintenance_pass_skipped, 7)), allSkips.parts)

        // Cleaned and skipped coexist as two separate parts
        val mixed = convergenceStatusRes(
            MaintenanceConvergenceState(1L, ConvergenceSummary(2, 0, 1, 0, 0, 0, 0, 0)),
        )
        assertEquals(
            listOf(
                PassStatusPart(R.string.maintenance_pass_cleaned, 2),
                PassStatusPart(R.string.maintenance_pass_skipped, 1),
            ),
            mixed.parts,
        )

        val clean = convergenceStatusRes(
            MaintenanceConvergenceState(1L, ConvergenceSummary(0, 0, 0, 0, 0, 0, 0, 0)),
        )
        assertEquals(listOf(PassStatusPart(R.string.maintenance_pass_clean)), clean.parts)
    }

    @Test
    fun allZeroConvergenceSummaryShowsTheSharedCleanLine() {
        val lines = convergenceDetailLines(ConvergenceSummary(0, 0, 0, 0, 0, 0, 0, 0))

        assertEquals(1, lines.size)
        assertEquals(R.string.maintenance_pass_clean, lines[0].resId)
        assertNull(lines[0].count)
    }

    @Test
    fun nullConvergenceSummaryShowsTheNoDataLine() {
        val lines = convergenceDetailLines(null)

        assertEquals(1, lines.size)
        assertEquals(R.string.maintenance_no_data, lines[0].resId)
        assertNull(lines[0].count)
    }

    @Test
    fun onlyNonZeroConvergenceCountersGetLinesInFieldOrder() {
        val lines = convergenceDetailLines(
            ConvergenceSummary(
                changed = 2,
                unbackedSongs = 0,
                unlinkedSongs = 1,
                customSongs = 0,
                unlinkedAlbums = 0,
                inconsistentAlbums = 3,
                countMismatchAlbums = 0,
                customAlbums = 0,
            ),
        )

        assertEquals(3, lines.size)
        assertEquals(R.string.maintenance_convergence_copies_rewritten, lines[0].resId)
        assertEquals(2, lines[0].count)
        assertEquals(R.string.maintenance_convergence_unlinked_songs, lines[1].resId)
        assertEquals(1, lines[1].count)
        assertEquals(R.string.maintenance_convergence_inconsistent_albums, lines[2].resId)
        assertEquals(3, lines[2].count)
    }

    @Test
    fun everyNonZeroConvergenceCounterGetsALine() {
        val lines = convergenceDetailLines(ConvergenceSummary(1, 2, 3, 4, 5, 6, 7, 8))

        assertEquals(8, lines.size)
        assertEquals(R.string.maintenance_convergence_copies_rewritten, lines[0].resId)
        assertEquals(1, lines[0].count)
        assertEquals(R.string.maintenance_convergence_custom_albums, lines[7].resId)
        assertEquals(8, lines[7].count)
    }

    @Test
    fun changedOnlyConvergenceSummaryShowsTheCopiesRewrittenLine() {
        val lines = convergenceDetailLines(ConvergenceSummary(3, 0, 0, 0, 0, 0, 0, 0))

        assertEquals(1, lines.size)
        assertEquals(R.string.maintenance_convergence_copies_rewritten, lines[0].resId)
        assertEquals(3, lines[0].count)
    }
}
