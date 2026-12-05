package app.n_zik.android.components.maintenance

import androidx.media3.exoplayer.offline.Download
import androidx.work.WorkInfo
import app.n_zik.android.R
import app.n_zik.android.core.maintenance.DedupGroupRecord
import app.n_zik.android.core.migration.ConvergenceSummary
import app.n_zik.android.core.maintenance.DedupGroupStatus
import app.n_zik.android.core.maintenance.DedupSkipReason
import app.n_zik.android.core.maintenance.DbCleanupLinkRecord
import app.n_zik.android.core.maintenance.MaintenanceConvergenceState
import app.n_zik.android.core.maintenance.DownloadRevalidationRecord
import app.n_zik.android.core.maintenance.MaintenanceDbCleanupState
import app.n_zik.android.core.maintenance.MaintenanceDownloadRevalidationState
import app.n_zik.android.core.maintenance.MaintenanceDownloadSelfHealState
import app.n_zik.android.core.maintenance.MaintenanceDedupState
import app.n_zik.android.updater.services.UpdateDownloadManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/**
 * Pure display helpers of the Maintenance sheet (spec "Maintenance — état de
 * l'app en un regard"): the sheet stays a dumb view, the mappings are tested
 * here. No Android context is needed (R is a constant class, WorkInfo is plain
 * Java), so this runs as a plain unit test.
 */
class MaintenanceSheetMappingTest {

    // ---- dedup group display ----

    @Test
    fun resolvedGroupShowsItsMergedCount() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.RESOLVED, mergedRows = 2))

        assertEquals(R.string.maintenance_status_resolved, display.statusResId)
        assertEquals(R.string.maintenance_dedup_merged, display.detailResId)
        assertEquals(2, display.detailArgs)
        assertNull(display.detailArgs2)
    }

    @Test
    fun resolvedGroupShowingBothMergedAndFlaggedUsesTheCombinedString() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.RESOLVED, mergedRows = 2, flaggedRows = 1))

        assertEquals(R.string.maintenance_status_resolved, display.statusResId)
        assertEquals(R.string.maintenance_dedup_merged_flagged, display.detailResId)
        assertEquals(2, display.detailArgs)
        assertEquals(1, display.detailArgs2)
    }

    @Test
    fun resolvedGroupWithoutMergesShowsItsFlaggedCount() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.RESOLVED, flaggedRows = 1))

        assertEquals(R.string.maintenance_status_resolved, display.statusResId)
        assertEquals(R.string.maintenance_dedup_flagged, display.detailResId)
        assertEquals(1, display.detailArgs)
        assertNull(display.detailArgs2)
    }

    @Test
    fun resolvedGroupWithoutMergesNorFlagsHasNoDetail() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.RESOLVED))

        assertEquals(R.string.maintenance_status_resolved, display.statusResId)
        assertNull(display.detailResId)
        assertNull(display.detailArgs)
        assertNull(display.detailArgs2)
    }

    @Test
    fun songResolvedGroupUsesTheSameDetailMapping() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.SONG_RESOLVED, mergedRows = 3))

        assertEquals(R.string.maintenance_status_song_resolved, display.statusResId)
        assertEquals(R.string.maintenance_dedup_merged, display.detailResId)
        assertEquals(3, display.detailArgs)
        assertNull(display.detailArgs2)
    }

    @Test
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

    @Test
    fun skippedGroupWithoutReasonHasNoDetail() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.SKIPPED))

        assertEquals(R.string.maintenance_status_skipped, display.statusResId)
        assertNull(display.detailResId)
        assertNull(display.detailArgs)
    }

    @Test
    fun deferredGroupHasNoDetail() {
        val display = dedupGroupDisplay(DedupGroupRecord("A", DedupGroupStatus.DEFERRED))

        assertEquals(R.string.maintenance_status_deferred, display.statusResId)
        assertNull(display.detailResId)
        assertNull(display.detailArgs)
    }

    // ---- scheduled jobs ----

    @Test
    fun absentJobsAreQuiet() {
        assertEquals(emptyList<JobSnapshot>(), abnormalJobs(emptyList()))
        assertEquals(
            emptyList<JobSnapshot>(),
            abnormalJobs(listOf(JobSnapshot("W", state = null, runAtStartTime = 0L))),
        )
    }

    @Test
    fun succeededJobsAreOk() {
        assertEquals(
            emptyList<JobSnapshot>(),
            abnormalJobs(listOf(JobSnapshot("W", state = WorkInfo.State.SUCCEEDED, runAtStartTime = 0L))),
        )
    }

    @Test
    fun failedAndCancelledJobsAreTheOnlyAbnormalOnes() {
        val failed = JobSnapshot("FAILED", state = WorkInfo.State.FAILED, runAtStartTime = 0L)
        val cancelled = JobSnapshot("CANCELLED", state = WorkInfo.State.CANCELLED, runAtStartTime = 0L)

        assertEquals(listOf(failed, cancelled), abnormalJobs(listOf(failed, cancelled)))
    }

    @Test
    fun inFlightJobsAreNotAbnormal() {
        // ENQUEUED / BLOCKED / RUNNING are in-flight states, not alarm states (review #3)
        val jobs = listOf(
            JobSnapshot("RUNNING", state = WorkInfo.State.RUNNING, runAtStartTime = 0L),
            JobSnapshot("ENQUEUED", state = WorkInfo.State.ENQUEUED, runAtStartTime = 1L),
            JobSnapshot("BLOCKED", state = WorkInfo.State.BLOCKED, runAtStartTime = 1L),
        )

        assertEquals(emptyList<JobSnapshot>(), abnormalJobs(jobs))
    }

    @Test
    fun workStateMapsToItsDisplayString() {
        assertEquals(R.string.maintenance_migration_done, workStateResId(WorkInfo.State.SUCCEEDED))
        assertEquals(R.string.maintenance_work_failed, workStateResId(WorkInfo.State.FAILED))
        assertEquals(R.string.maintenance_work_running, workStateResId(WorkInfo.State.RUNNING))
        assertEquals(R.string.maintenance_work_pending, workStateResId(WorkInfo.State.ENQUEUED))
        assertEquals(R.string.maintenance_work_cancelled, workStateResId(WorkInfo.State.CANCELLED))
    }

    @Test
    fun dbCleanupEmptyResMapsNoDataCleanAndCounterSentence() {
        assertEquals(R.string.maintenance_no_data to null, dbCleanupEmptyRes(null))
        assertEquals(
            R.string.maintenance_pass_clean to null,
            dbCleanupEmptyRes(MaintenanceDbCleanupState(timestamp = 1L, removed = 0)),
        )
        // A state predating per-link records (no `links` array) still answers the
        // counter sentence — now with its argument (the literal `%d` bug)
        assertEquals(
            R.string.maintenance_pass_cleaned to 3,
            dbCleanupEmptyRes(MaintenanceDbCleanupState(timestamp = 1L, removed = 3)),
        )
    }

    @Test
    fun dbCleanupLinesMapsOneLinePerRemovedLink() {
        val state = MaintenanceDbCleanupState(
            timestamp = 1L,
            removed = 2,
            removedLinks = listOf(
                DbCleanupLinkRecord("Song A", "Artist X"),
                DbCleanupLinkRecord("Song B", null),
            ),
        )

        val lines = dbCleanupLines(state)

        assertEquals(2, lines.size)
        assertEquals("Song A", lines[0].name)
        assertEquals("Artist X", lines[0].status)
        assertEquals("Song B", lines[1].name)
        assertEquals("", lines[1].status)
        assertTrue(dbCleanupLines(null).isEmpty())
    }

    // ---- download re-validation (S1) / self-heal (S2) rows ----

    @Test
    fun downloadRevalidationLinesMapsOneLinePerRemovedTrack() {
        val state = MaintenanceDownloadRevalidationState(
            timestamp = 1L,
            removed = 2,
            removedTracks = listOf(
                DownloadRevalidationRecord("ABXtWqmArUU", "Artist X - Song A"),
                DownloadRevalidationRecord("na47wMFfQCo", "na47wMFfQCo"),
            ),
        )

        val lines = downloadRevalidationLines(state)

        assertEquals(2, lines.size)
        assertEquals("Artist X - Song A", lines[0].name)
        assertEquals("ABXtWqmArUU", lines[0].status)
        assertEquals("na47wMFfQCo", lines[1].name)
        assertEquals("na47wMFfQCo", lines[1].status)
        assertTrue(downloadRevalidationLines(null).isEmpty())
    }

    @Test
    fun downloadRevalidationEmptyResMapsNoDataCleanAndCounterSentence() {
        assertEquals(R.string.maintenance_no_data to null, downloadRevalidationEmptyRes(null))
        assertEquals(
            R.string.maintenance_pass_clean to null,
            downloadRevalidationEmptyRes(MaintenanceDownloadRevalidationState(timestamp = 1L, removed = 0)),
        )
        assertEquals(
            R.string.maintenance_pass_cleaned to 3,
            downloadRevalidationEmptyRes(MaintenanceDownloadRevalidationState(timestamp = 1L, removed = 3)),
        )
    }

    @Test
    fun downloadSelfHealLinesMapsOnlyTheHealedTrack() {
        val lines = downloadSelfHealLines(
            MaintenanceDownloadSelfHealState(timestamp = 1L, mediaId = "ABXtWqmArUU", title = "Artist X - Song A"),
        )

        assertEquals(1, lines.size)
        assertEquals("Artist X - Song A", lines[0].name)
        assertEquals("ABXtWqmArUU", lines[0].status)
        assertTrue(downloadSelfHealLines(null).isEmpty())
        // The startup clean run has no lines (the expanded row shows the clean sentence)
        assertTrue(
            downloadSelfHealLines(MaintenanceDownloadSelfHealState(timestamp = 1L, mediaId = "", title = "")).isEmpty()
        )
    }

    // ---- shared pass-status cells (the settings card's table reuses them) ----

    @Test
    fun dedupStatusResListsEveryNonZeroStateSeparately() {
        val noData = dedupStatusRes(null)
        assertEquals(listOf(PassStatusPart(R.string.maintenance_no_data)), noData.parts)

        // One part per non-zero STATE, in fixed order (cleaned / skipped / deferred) —
        // the states are never combined into one word (user decision 2026-10-23);

        // cleaned counts the groups actually resolved (primary plus song-fallback)
        val mixed = dedupStatusRes(
            MaintenanceDedupState(
                timestamp = 1L,
                groups = 4,
                resolved = 2,
                songResolved = 1,
                merged = 3,
                flagged = 1,
                skipped = 1,
                deferred = 0,
                localKept = 0,
                records = emptyList(),
            ),
        )
        assertEquals(
            listOf(
                PassStatusPart(R.string.maintenance_pass_cleaned, 3),
                PassStatusPart(R.string.maintenance_pass_skipped, 1),
            ),
            mixed.parts,
        )

        // Skipped and deferred are two distinct words, never one combined counter —
        // the per-group reasons stay in the expansion lines
        val skippedAndDeferred = dedupStatusRes(
            MaintenanceDedupState(
                timestamp = 1L,
                groups = 3,
                resolved = 0,
                songResolved = 0,
                merged = 0,
                flagged = 0,
                skipped = 2,
                deferred = 1,
                localKept = 0,
                records = emptyList(),
            ),
        )
        assertEquals(
            listOf(
                PassStatusPart(R.string.maintenance_pass_skipped, 2),
                PassStatusPart(R.string.maintenance_pass_deferred, 1),
            ),
            skippedAndDeferred.parts,
        )

        // An empty run answers the clean sentence, not a "0 · 0 · 0" counter line
        val clean = dedupStatusRes(
            MaintenanceDedupState(
                timestamp = 1L,
                groups = 0,
                resolved = 0,
                songResolved = 0,
                merged = 0,
                flagged = 0,
                skipped = 0,
                deferred = 0,
                localKept = 0,
                records = emptyList(),
            ),
        )
        assertEquals(listOf(PassStatusPart(R.string.maintenance_pass_clean)), clean.parts)
    }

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
    fun dbCleanupStatusResMapsRemovedCleanAndNoData() {
        // Removal-only pass: a single counter part, never several
        assertEquals(listOf(PassStatusPart(R.string.maintenance_no_data)), dbCleanupStatusRes(null).parts)
        assertEquals(
            listOf(PassStatusPart(R.string.maintenance_pass_cleaned, 2)),
            dbCleanupStatusRes(MaintenanceDbCleanupState(timestamp = 1L, removed = 2)).parts,
        )
        assertEquals(
            listOf(PassStatusPart(R.string.maintenance_pass_clean)),
            dbCleanupStatusRes(MaintenanceDbCleanupState(timestamp = 1L, removed = 0)).parts,
        )
    }

    @Test
    fun downloadRevalidationStatusResMapsRemovedCleanAndNoData() {
        assertEquals(listOf(PassStatusPart(R.string.maintenance_no_data)), downloadRevalidationStatusRes(null).parts)
        assertEquals(
            listOf(PassStatusPart(R.string.maintenance_pass_cleaned, 2)),
            downloadRevalidationStatusRes(MaintenanceDownloadRevalidationState(timestamp = 1L, removed = 2)).parts,
        )
        assertEquals(
            listOf(PassStatusPart(R.string.maintenance_pass_clean)),
            downloadRevalidationStatusRes(MaintenanceDownloadRevalidationState(timestamp = 1L, removed = 0)).parts,
        )
    }

    @Test
    fun downloadSelfHealStatusResMapsNoDataCleanAndHealed() {
        // A missing state is "No data" (before the first startup run)
        assertEquals(listOf(PassStatusPart(R.string.maintenance_no_data)), downloadSelfHealStatusRes(null).parts)

        // The startup clean run (empty mediaId) answers the clean sentence
        val clean = downloadSelfHealStatusRes(
            MaintenanceDownloadSelfHealState(timestamp = 1L, mediaId = "", title = ""),
        )
        assertEquals(listOf(PassStatusPart(R.string.maintenance_pass_clean)), clean.parts)

        val healed = downloadSelfHealStatusRes(
            MaintenanceDownloadSelfHealState(timestamp = 1L, mediaId = "ABXtWqmArUU", title = "Artist X - Song A"),
        )
        assertEquals(listOf(PassStatusPart(R.string.maintenance_pass_cleaned, 1)), healed.parts)
    }

    // ---- convergence detail lines (the expanded convergence row) ----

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

    @Test
    fun allFivePassStatusesShareTheSameWordsPerState() {
        // User decision 2026-10-23: every row answers one shared fixed sentence —
        // "No data" without a state, "Nothing to clean" on an all-zero run
        for (status in listOf(
            dedupStatusRes(
                MaintenanceDedupState(
                    timestamp = 1L,
                    groups = 0,
                    resolved = 0,
                    songResolved = 0,
                    merged = 0,
                    flagged = 0,
                    skipped = 0,
                    deferred = 0,
                    localKept = 0,
                    records = emptyList(),
                ),
            ),
            convergenceStatusRes(MaintenanceConvergenceState(1L, ConvergenceSummary(0, 0, 0, 0, 0, 0, 0, 0))),
            dbCleanupStatusRes(MaintenanceDbCleanupState(timestamp = 1L, removed = 0)),
            downloadRevalidationStatusRes(MaintenanceDownloadRevalidationState(timestamp = 1L, removed = 0)),
            downloadSelfHealStatusRes(MaintenanceDownloadSelfHealState(timestamp = 1L, mediaId = "", title = "")),
        )) {
            assertEquals(listOf(PassStatusPart(R.string.maintenance_pass_clean)), status.parts)
        }
        for (status in listOf(
            dedupStatusRes(null),
            convergenceStatusRes(null),
            dbCleanupStatusRes(null),
            downloadRevalidationStatusRes(null),
            downloadSelfHealStatusRes(null),
        )) {
            assertEquals(listOf(PassStatusPart(R.string.maintenance_no_data)), status.parts)
        }
        // The multi-counter cells: the removal-only passes answer the shared
        // "N item(s) cleaned" part; the per-counter words (resolved / skipped /

        // per-reason skips) are pinned by the dedicated tests above
        assertEquals(
            listOf(PassStatusPart(R.string.maintenance_pass_cleaned, 2)),
            dbCleanupStatusRes(MaintenanceDbCleanupState(timestamp = 1L, removed = 2)).parts,
        )
        assertEquals(
            listOf(PassStatusPart(R.string.maintenance_pass_cleaned, 2)),
            downloadRevalidationStatusRes(MaintenanceDownloadRevalidationState(timestamp = 1L, removed = 2)).parts,
        )
    }

    @Test
    fun passHasStateOnlyForCountedStateWords() {
        // The fixed sentences carry no state part: the expansion never repeats them on top
        assertFalse(passHasState(dedupStatusRes(null)))
        assertFalse(passHasState(convergenceStatusRes(MaintenanceConvergenceState(1L, ConvergenceSummary(0, 0, 0, 0, 0, 0, 0, 0)))))
        assertFalse(passHasState(PassStatus.NothingToClean))

        // A status with at least one counted state part becomes the expansion's top
        // summary line (the state words and their totals stay visible in the detail)
        assertTrue(passHasState(dedupStatusRes(MaintenanceDedupState(1L, 1, 0, 0, 0, 0, 1, 0, 0, emptyList()))))
        assertTrue(passHasState(convergenceStatusRes(MaintenanceConvergenceState(1L, ConvergenceSummary(0, 0, 0, 0, 1, 0, 0, 0)))))
        assertTrue(passHasState(dbCleanupStatusRes(MaintenanceDbCleanupState(timestamp = 1L, removed = 2))))
        assertTrue(passHasState(downloadSelfHealStatusRes(MaintenanceDownloadSelfHealState(timestamp = 1L, mediaId = "abc123", title = "Title"))))
    }

    // ---- jobs detail lines (the expanded jobs row) ----

    @Test
    fun jobDetailLinesSortAlphabeticallyAndFlagTheAbnormalOnes() {
        val lines = jobDetailLines(
            listOf(
                JobSnapshot("B", state = WorkInfo.State.FAILED, runAtStartTime = 0L),
                JobSnapshot("A", state = WorkInfo.State.SUCCEEDED, runAtStartTime = 0L),
                JobSnapshot("C", state = WorkInfo.State.CANCELLED, runAtStartTime = 0L),
            ),
        )

        assertEquals(listOf("A", "B", "C"), lines.map { it.name })
        assertEquals(false, lines[0].abnormal)
        assertEquals(R.string.maintenance_migration_done, lines[0].stateResId)
        assertEquals(true, lines[1].abnormal)
        assertEquals(R.string.maintenance_work_failed, lines[1].stateResId)
        assertEquals(true, lines[2].abnormal)
        assertEquals(R.string.maintenance_work_cancelled, lines[2].stateResId)
    }

    @Test
    fun allOkJobsAreNeutralAndANeverEnqueuedJobAnswersNeverRun() {
        val lines = jobDetailLines(
            listOf(
                JobSnapshot("A", state = WorkInfo.State.RUNNING, runAtStartTime = 0L),
                JobSnapshot("B", state = null, runAtStartTime = 0L),
            ),
        )

        assertEquals(2, lines.size)
        assertEquals(false, lines.any { it.abnormal })
        assertEquals(R.string.maintenance_work_running, lines[0].stateResId)
        assertEquals(R.string.maintenance_work_never, lines[1].stateResId)
    }

    @Test
    fun absentOrEmptyJobsAnswerNoLines() {
        assertEquals(emptyList<JobDetailLine>(), jobDetailLines(null))
        assertEquals(emptyList<JobDetailLine>(), jobDetailLines(emptyList()))
    }

    // ---- sync row (accounts-card alignment) ----

    @Test
    fun syncRowRunningKeepsItsOwnWordingInAccent() {
        val row = syncRow(true, 1_000_000L, 500_000L)

        assertEquals(R.string.maintenance_sync_ytm_running, row.resId)
        assertNull(row.arg)
        assertEquals(RowColorKey.Accent, row.color)
    }

    @Test
    fun syncRowIdleShowsTheRelativeWholeMinutesInMuted() {
        // 3 minutes and 59 seconds ago -> 3 whole minutes
        val row = syncRow(false, 1_000_000L, 779_000L)

        assertEquals(R.string.sync_status_last, row.resId)
        assertEquals(3L, row.arg)
        assertEquals(RowColorKey.Secondary, row.color)
    }

    @Test
    fun syncRowNeverSyncedReusesTheCardResourceInMuted() {
        val row = syncRow(false, 1_000_000L, 0L)

        assertEquals(R.string.sync_status_never, row.resId)
        assertNull(row.arg)
        assertEquals(RowColorKey.Secondary, row.color)
    }

    @Test
    fun syncRowClockRollbackNeverRendersNegativeMinutes() {
        // lastSync in the future (NTP / user clock rollback): clamped to 0, not negative
        val row = syncRow(false, 1_000_000L, 1_500_000L)

        assertEquals(R.string.sync_status_last, row.resId)
        assertEquals(0L, row.arg)
        assertEquals(RowColorKey.Secondary, row.color)
    }

    // ---- listen-together color key (ConnectionStatusCard alignment) ----

    @Test
    fun ltColorKeyAlignsWithTheConnectionCard() {
        assertEquals(RowColorKey.Accent, ltColorKey(R.string.maintenance_lt_connected))
        assertEquals(RowColorKey.AccentSoft, ltColorKey(R.string.maintenance_lt_connecting))
        assertEquals(RowColorKey.AccentSoft, ltColorKey(R.string.maintenance_lt_reconnecting))
        assertEquals(RowColorKey.Red, ltColorKey(R.string.maintenance_lt_error))
        assertEquals(RowColorKey.Secondary, ltColorKey(R.string.maintenance_lt_disconnected))
        assertEquals(RowColorKey.Secondary, ltColorKey(null))
    }

    // ---- update row (About-card alignment) ----

    @Test
    fun updateRowWithoutTheFeatureIsNotAvailable() {
        val row = updateRow(false, true, UpdateDownloadManager.DownloadState.Idle)

        assertEquals(R.string.maintenance_update_unavailable, row.resId)
        assertEquals(RowColorKey.Secondary, row.color)
    }

    @Test
    fun updateRowIdleWithKnownVersionIsAvailableInAccent() {
        val row = updateRow(true, true, UpdateDownloadManager.DownloadState.Idle)

        assertEquals(R.string.updates_available, row.resId)
        assertEquals(RowColorKey.Accent, row.color)
    }

    @Test
    fun updateRowIdleWithoutKnownVersionIsUpToDate() {
        val row = updateRow(true, false, UpdateDownloadManager.DownloadState.Idle)

        assertEquals(R.string.updates_up_to_date, row.resId)
        assertEquals(RowColorKey.Secondary, row.color)
    }

    @Test
    fun updateRowDownloadStatesKeepTheirMapping() {
        val completed = updateRow(true, false, UpdateDownloadManager.DownloadState.Completed("file.apk"))
        assertEquals(R.string.maintenance_update_completed, completed.resId)
        assertEquals(RowColorKey.Secondary, completed.color)

        val failed = updateRow(true, false, UpdateDownloadManager.DownloadState.Failed("network"))
        assertEquals(R.string.maintenance_update_failed, failed.resId)
        assertEquals(RowColorKey.Red, failed.color)
    }

    // ---- MusicBrainz cooldown ----

    @Test
    fun mbCooldownRoundsSecondsUpToWholeMinutes() {
        assertEquals(0L, mbCooldownMinutes(0L))
        assertEquals(1L, mbCooldownMinutes(1L))
        assertEquals(1L, mbCooldownMinutes(60L))
        assertEquals(2L, mbCooldownMinutes(61L))
        assertEquals(2L, mbCooldownMinutes(120L))
    }

    // ---- debug logs row (state mapping: off / on / on-but-restart-needed) ----

    @Test
    fun debugLogsOffMapsToOff() {
        val row = debugLogsRow(false, false)

        assertEquals(R.string.maintenance_debug_off, row.baseResId)
        assertFalse(row.restartNeeded)
    }

    @Test
    fun debugLogsOnWithLogFileMapsToPlainOn() {
        val row = debugLogsRow(true, true)

        assertEquals(R.string.maintenance_debug_on, row.baseResId)
        assertFalse(row.restartNeeded)
    }

    @Test
    fun debugLogsOnWithoutLogFileFlagsRestartNeeded() {
        val row = debugLogsRow(true, false)

        assertEquals(R.string.maintenance_debug_on, row.baseResId)
        assertTrue(row.restartNeeded)
    }

    // ---- downloads detail line (state mapping) ----

    @Test
    fun downloadWaitingMapsToWaitingInAccent() {
        val line = downloadDetailLine("Artist - Title", Download.STATE_QUEUED)

        assertEquals(R.string.maintenance_download_queued, line.stateResId)
        assertEquals(RowColorKey.Accent, line.color)
    }

    @Test
    fun downloadInProgressMapsToInProgressInAccent() {
        val downloading = downloadDetailLine("Artist - Title", Download.STATE_DOWNLOADING)
        assertEquals(R.string.maintenance_download_in_progress, downloading.stateResId)
        assertEquals(RowColorKey.Accent, downloading.color)

        val restarting = downloadDetailLine("Artist - Title", Download.STATE_RESTARTING)
        assertEquals(R.string.maintenance_download_in_progress, restarting.stateResId)
        assertEquals(RowColorKey.Accent, restarting.color)
    }

    @Test
    fun downloadCompletedMapsToCompletedInNeutral() {
        val line = downloadDetailLine("Artist - Title", Download.STATE_COMPLETED)

        assertEquals(R.string.maintenance_download_completed, line.stateResId)
        assertEquals(RowColorKey.Secondary, line.color)
    }

    @Test
    fun downloadFailedMapsToFailedInRed() {
        val line = downloadDetailLine("Artist - Title", Download.STATE_FAILED)

        assertEquals(R.string.maintenance_download_failed, line.stateResId)
        assertEquals(RowColorKey.Red, line.color)
    }

    @Test
    fun downloadPausedMapsToPausedInBlue() {
        val line = downloadDetailLine("Artist - Title", Download.STATE_STOPPED)

        assertEquals(R.string.maintenance_downloads_paused, line.stateResId)
        assertEquals(RowColorKey.Blue, line.color)
    }

    @Test
    fun blankDownloadTitleFallsBackToUnknownTitle() {
        assertEquals(R.string.metadata_unknown_title, downloadDetailLine(null, Download.STATE_COMPLETED).titleResId)
        assertEquals(R.string.metadata_unknown_title, downloadDetailLine("   ", Download.STATE_COMPLETED).titleResId)
        assertNull(downloadDetailLine("Artist - Title", Download.STATE_COMPLETED).titleResId)
    }

    // ---- last crash block ----

    private fun crashBlock(timestamp: String, stackLine: String, causedBy: String? = null) = buildString {
        appendLine(timestamp)
        appendLine()
        appendLine("N-Zik Crash Report")
        appendLine()
        appendLine("Device: test device")
        appendLine()
        appendLine("Stacktrace:")
        appendLine("=".repeat(50))
        appendLine()
        appendLine(stackLine)
        appendLine("\tat com.example.App.main(App.kt:1)")
        if (causedBy != null) {
            appendLine()
            appendLine("Caused by: $causedBy")
            appendLine("\tat com.example.App.root(App.kt:2)")
        }
    }

    @Test
    fun singleCrashBlockParsesTimestampAndFirstStackLine() {
        val block = crashBlock("2026-09-26T14:30:45.123", "java.lang.RuntimeException: Boom")

        val parsed = parseLastCrashBlock(block)

        assertEquals("2026-09-26T14:30:45.123", parsed?.first)
        assertEquals("java.lang.RuntimeException: Boom", parsed?.second)
    }

    @Test
    fun lastCrashBlockWinsOverEarlierOnes() {
        val content = crashBlock("2026-09-01T10:00:00.000", "java.lang.RuntimeException: First") +
            crashBlock("2026-09-26T14:30:45.123", "java.lang.IllegalStateException: Second")

        val parsed = parseLastCrashBlock(content)

        assertEquals("2026-09-26T14:30:45.123", parsed?.first)
        assertEquals("java.lang.IllegalStateException: Second", parsed?.second)
    }

    @Test
    fun crashBlockWithoutTimestampDoesNotParse() {
        assertNull(parseLastCrashBlock(crashBlock("not a timestamp", "java.lang.RuntimeException: Boom").lines().drop(1).joinToString("\n")))
    }

    @Test
    fun crashBlockWithoutStacktraceDoesNotParse() {
        val content = buildString {
            appendLine("2026-09-26T14:30:45.123")
            appendLine()
            appendLine("N-Zik Crash Report")
            appendLine()
            appendLine("Device: test device")
        }

        assertNull(parseLastCrashBlock(content))
    }

    @Test
    fun stacktraceWithoutAReadableLineDoesNotParse() {
        val content = buildString {
            appendLine("2026-09-26T14:30:45.123")
            appendLine()
            appendLine("Stacktrace:")
            appendLine("=".repeat(50))
            appendLine()
        }

        assertNull(parseLastCrashBlock(content))
    }

    @Test
    fun countCrashBlocksCountsEveryCompleteBlock() {
        val content = crashBlock("2026-09-01T10:00:00.000", "java.lang.RuntimeException: First") +
            crashBlock("2026-09-26T14:30:45.123", "java.lang.IllegalStateException: Second")

        assertEquals(2, countCrashBlocks(content))
    }

    @Test
    fun countCrashBlocksIgnoresABlockCutOffWithoutStacktrace() {
        // A timestamp flushed by a brutal kill but the Stacktrace: marker missing:
        // the truncated block is not a complete crash record
        val content = crashBlock("2026-09-01T10:00:00.000", "java.lang.RuntimeException: First") +
            buildString {
                appendLine("2026-09-26T14:30:45.123")
                appendLine()
                appendLine("N-Zik Crash Report")
            }

        assertEquals(1, countCrashBlocks(content))
    }

    @Test
    fun countCrashBlocksIsZeroForEmptyContent() {
        assertEquals(0, countCrashBlocks(""))
    }

    // A trailing block cut off by a brutal process death must not hide the previous
    // complete block (the crash row must not report "None" while an older block is

    // still readable).

    @Test
    fun aPartialLastBlockFallsBackToThePreviousCompleteBlock() {
        val content = crashBlock("2026-09-01T10:00:00.000", "java.lang.RuntimeException: First") +
            buildString {
                appendLine("2026-09-26T14:30:45.123")
                appendLine()
                appendLine("N-Zik Crash Report")
            }

        val parsed = parseLastCrashBlock(content)

        assertEquals("2026-09-01T10:00:00.000", parsed?.first)
        assertEquals("java.lang.RuntimeException: First", parsed?.second)
    }

    @Test
    fun aMarkerWithoutAStackLineFallsBackToThePreviousCompleteBlock() {
        val content = crashBlock("2026-09-01T10:00:00.000", "java.lang.RuntimeException: First") +
            buildString {
                appendLine("2026-09-26T14:30:45.123")
                appendLine("Stacktrace:")
                appendLine("=".repeat(50))
            }

        val parsed = parseLastCrashBlock(content)

        assertEquals("2026-09-01T10:00:00.000", parsed?.first)
        assertEquals("java.lang.RuntimeException: First", parsed?.second)
    }

    @Test
    fun aSinglePartialBlockParsesNothing() {
        val content = buildString {
            appendLine("2026-09-26T14:30:45.123")
            appendLine("Stacktrace:")
        }

        assertNull(parseLastCrashBlock(content))
    }

    // ---- formatting ----

    @Test
    fun formatTimestampUsesTheRequestedLocaleAndZone() {
        val timestamp = 1_750_000_000_000L
        val french = formatTimestamp(timestamp, java.util.Locale.FRANCE, ZoneOffset.UTC)
        val american = formatTimestamp(timestamp, java.util.Locale.US, ZoneOffset.ofHours(-4))
        assertTrue(french.contains("juin") && french.contains("15:06"))
        assertTrue(american.contains("Jun") && american.contains("11:06"))
    }

    @Test
    fun lastRunLinePutsTheDateInFrontOfTheStatus() {
        // 1750000000000 ms = 2025-06-15T15:06:40Z
        val line = lastRunLine(1_750_000_000_000L, "3 copies rewritten", "No data", java.util.Locale.FRANCE, ZoneOffset.UTC)

        assertEquals(formatTimestamp(1_750_000_000_000L, java.util.Locale.FRANCE, ZoneOffset.UTC) + " · 3 copies rewritten", line)
    }

    @Test
    fun lastRunLineAnswersNoDataWithoutATimestamp() {
        assertEquals("No data", lastRunLine(null, "3 copies rewritten", "No data", java.util.Locale.FRANCE))
    }

    @Test
    fun emptyDownloadSessionShowsPersistedPause() {
        assertEquals(R.string.maintenance_downloads_paused, emptyDownloadSessionStatusRes(paused = true))
        assertEquals(R.string.maintenance_downloads_none, emptyDownloadSessionStatusRes(paused = false))
    }
}
