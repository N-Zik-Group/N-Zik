package app.n_zik.android.feature.maintenance.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import app.n_zik.android.R
import app.n_zik.android.core.maintenance.DedupGroupRecord
import app.n_zik.android.core.maintenance.DedupGroupStatus
import app.n_zik.android.core.maintenance.DedupSkipReason

internal object MaintenanceDedupDetailCases {
    fun resolvedGroupShowsItsMergedCount() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.RESOLVED, mergedRows = 2))

        assertEquals(R.string.maintenance_status_resolved, display.statusResId)
        assertEquals(R.string.maintenance_dedup_merged, display.detailResId)
        assertEquals(2, display.detailArgs)
        assertNull(display.detailArgs2)
    }

    fun resolvedGroupShowingBothMergedAndFlaggedUsesTheCombinedString() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.RESOLVED, mergedRows = 2, flaggedRows = 1))

        assertEquals(R.string.maintenance_status_resolved, display.statusResId)
        assertEquals(R.string.maintenance_dedup_merged_flagged, display.detailResId)
        assertEquals(2, display.detailArgs)
        assertEquals(1, display.detailArgs2)
    }

    fun resolvedGroupWithoutMergesShowsItsFlaggedCount() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.RESOLVED, flaggedRows = 1))

        assertEquals(R.string.maintenance_status_resolved, display.statusResId)
        assertEquals(R.string.maintenance_dedup_flagged, display.detailResId)
        assertEquals(1, display.detailArgs)
        assertNull(display.detailArgs2)
    }

    fun resolvedGroupWithoutMergesNorFlagsHasNoDetail() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.RESOLVED))

        assertEquals(R.string.maintenance_status_resolved, display.statusResId)
        assertNull(display.detailResId)
        assertNull(display.detailArgs)
        assertNull(display.detailArgs2)
    }

    fun songResolvedGroupUsesTheSameDetailMapping() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.SONG_RESOLVED, mergedRows = 3))

        assertEquals(R.string.maintenance_status_song_resolved, display.statusResId)
        assertEquals(R.string.maintenance_dedup_merged, display.detailResId)
        assertEquals(3, display.detailArgs)
        assertNull(display.detailArgs2)
    }

    fun skippedGroupsShowTheirReason() {
        assertEquals(
            R.string.maintenance_skip_custom_name,
            dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.SKIPPED, skipReason = DedupSkipReason.CUSTOM_NAME)).detailResId,
        )
        assertEquals(
            R.string.maintenance_skip_offline,
            dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.SKIPPED, skipReason = DedupSkipReason.OFFLINE)).detailResId,
        )
        assertEquals(
            R.string.maintenance_skip_no_candidate,
            dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.SKIPPED, skipReason = DedupSkipReason.NO_UNANIMOUS_CANDIDATE)).detailResId,
        )
        assertEquals(
            R.string.maintenance_skip_network_failure,
            dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.SKIPPED, skipReason = DedupSkipReason.NETWORK_FAILURE)).detailResId,
        )
    }

    fun skippedGroupWithoutReasonHasNoDetail() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.SKIPPED))

        assertEquals(R.string.maintenance_status_skipped, display.statusResId)
        assertNull(display.detailResId)
        assertNull(display.detailArgs)
    }

    fun deferredGroupHasNoDetail() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.DEFERRED))

        assertEquals(R.string.maintenance_status_deferred, display.statusResId)
        assertNull(display.detailResId)
        assertNull(display.detailArgs)
    }
}
