package app.n_zik.android.core.migration

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.core.migration.ArtistDedupReportCases.customNameGroupRecordCarriesTheCustomNameReason
import app.n_zik.android.core.migration.ArtistDedupReportCases.deferredGroupRecordHasNoReasonNorCounters
import app.n_zik.android.core.migration.ArtistDedupReportCases.networkFailureGroupRecordCarriesTheNetworkFailureReason
import app.n_zik.android.core.migration.ArtistDedupReportCases.offlineGroupRecordCarriesTheOfflineReason
import app.n_zik.android.core.migration.ArtistDedupReportCases.oneRecordPerJudgedGroupCoversEveryTerminalBranch
import app.n_zik.android.core.migration.ArtistDedupReportCases.resolvedGroupRecordCarriesMergedAndFlaggedCounts
import app.n_zik.android.core.migration.ArtistDedupReportCases.runWithoutDedupableGroupsYieldsNoRecords
import app.n_zik.android.core.migration.ArtistDedupReportCases.songResolvedGroupRecordCarriesMergedCount
import app.n_zik.android.core.migration.ArtistDedupReportCases.unprovableRowRecordCarriesTheNoUnanimousReason
import app.n_zik.android.core.migration.ArtistDedupTestDoubles.FakeResolver
import app.n_zik.android.models.SongArtistMap

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
internal class SameNameArtistDedupTest : SameNameArtistDedupTestBase() {
    @Test
    fun rowWithSearchBrowseIdIsKeptAndOthersMerged() = runTest {
        insertSong("s1")
        insertSong("s2")
        insertSong("s3")
        insertArtist("TOPIC_A", "Camellia", thumbnail = "T")
        insertArtist("TRUTH_ID", "Camellia", thumbnail = "T")
        insertLink("s1", "TOPIC_A")
        insertLink("s2", "TOPIC_A")
        insertLink("s3", "TRUTH_ID")

        val result = run(FakeResolver(mapOf("Camellia" to resolved("TRUTH_ID", "Camellia", "T"))))

        assertEquals(1, result.merged)
        assertNull(db.artistTable.findByIdDirect("TOPIC_A"))
        assertNotNull(db.artistTable.findByIdDirect("TRUTH_ID"))
        // The truth row is pinned to the group name, marked custom
        assertEquals("modified:Camellia", db.artistTable.findByIdDirect("TRUTH_ID")?.name)
        // The topic row's songs were re-linked onto the truth row before deletion
        assertEquals(setOf("s1", "s2", "s3"), linksOf("TRUTH_ID").map { it.songId }.toSet())
    }

    @Test
    fun canonicalRowIsCreatedWhenNoLocalRowMatches() = runTest {
        insertSong("s1")
        insertSong("s2")
        insertArtist("OLD_A", "Aoi", thumbnail = "T")
        insertArtist("OLD_B", "Aoi", thumbnail = "T")
        insertLink("s1", "OLD_A")
        insertLink("s2", "OLD_B")

        val result = run(FakeResolver(mapOf("Aoi" to resolved("CANON_ID", "Aoi", "T"))))

        assertEquals(2, result.merged)
        assertNull(db.artistTable.findByIdDirect("OLD_A"))
        assertNull(db.artistTable.findByIdDirect("OLD_B"))
        val canonical = db.artistTable.findByIdDirect("CANON_ID")
        assertNotNull(canonical)
        assertEquals("modified:Aoi", canonical?.name)
        assertEquals("T", canonical?.thumbnailUrl)
        assertEquals(setOf("s1", "s2"), linksOf("CANON_ID").map { it.songId }.toSet())
    }

    @Test
    fun songAlreadyLinkedToTruthKeepsSingleLink() = runTest {
        // s1 is linked to BOTH the row being merged and the truth row
        insertSong("s1")
        insertArtist("TOPIC_A", "Camellia", thumbnail = "T")
        insertArtist("TRUTH_ID", "Camellia", thumbnail = "T")
        insertLink("s1", "TOPIC_A")
        insertLink("s1", "TRUTH_ID")

        val result = run(FakeResolver(mapOf("Camellia" to resolved("TRUTH_ID", "Camellia", "T"))))

        assertEquals(1, result.merged)
        assertEquals(
            listOf(SongArtistMap("s1", "TRUTH_ID")),
            db.songArtistMapTable.pairsBySongIdDirect("s1")
        )
    }

    @Test
    fun identicalStoredImagesAreMergedEvenWhenSearchThumbDiffers() =
        identicalStoredImagesAreMergedEvenWhenSearchThumbDiffersScenario()

    @Test
    fun truthRowImageIsTheReference() =
        truthRowImageIsTheReferenceScenario()

    @Test
    fun majorityImageMergedMinorityFlagged() =
        majorityImageMergedMinorityFlaggedScenario()

    @Test
    fun tiedDifferentImagesAreAllFlagged() =
        tiedDifferentImagesAreAllFlaggedScenario()

    @Test
    fun nullImageInConflictingGroupIsFlagged() =
        nullImageInConflictingGroupIsFlaggedScenario()

    @Test
    fun rowWithoutImageIsMergedAnyway() =
        rowWithoutImageIsMergedAnywayScenario()

    @Test
    fun followMovesToTruthRowWhenMergedRowIsFollowed() =
        followMovesToTruthRowWhenMergedRowIsFollowedScenario()

    @Test
    fun dislikeMovesToTruthRowWhenMergedRowIsDisliked() =
        dislikeMovesToTruthRowWhenMergedRowIsDislikedScenario()

    @Test
    fun existingFollowOnTruthIsNotClobbered() =
        existingFollowOnTruthIsNotClobberedScenario()

    @Test
    fun localArtistRowsAreNeverMerged() =
        localArtistRowsAreNeverMergedScenario()

    @Test
    fun onlineDuplicateWithLegacyLocalTrackKeepsItsLinks() =
        onlineDuplicateWithLegacyLocalTrackKeepsItsLinksScenario()

    @Test
    fun groupOfOnlyLocalRowsIsSkippedWithoutNetwork() = runTest {
        insertArtist("LOCAL_ARTIST_a", "solo")
        insertArtist("LOCAL_ARTIST_b", "solo")

        val resolver = FakeResolver(mapOf("solo" to resolved("ID", "solo")))
        val result = run(resolver)

        assertEquals(0, result.merged)
        assertEquals(0, resolver.calls)
        assertNotNull(db.artistTable.findByIdDirect("LOCAL_ARTIST_a"))
        assertNotNull(db.artistTable.findByIdDirect("LOCAL_ARTIST_b"))
    }

    @Test
    fun noSearchMatchLeavesGroupUntouched() = runTest {
        insertSong("s1")
        insertArtist("A", "Nobody")
        insertArtist("B", "Nobody")
        insertLink("s1", "A")

        val result = run(FakeResolver(emptyMap()))

        assertEquals(1, result.skipped)
        assertEquals(0, result.merged)
        assertNotNull(db.artistTable.findByIdDirect("A"))
        assertNotNull(db.artistTable.findByIdDirect("B"))
        assertEquals(setOf("s1"), linksOf("A").map { it.songId }.toSet())
    }

    @Test
    fun offlineSkipsResolution() = runTest {
        insertArtist("A", "Aoi")
        insertArtist("B", "Aoi")

        val resolver = FakeResolver(mapOf("Aoi" to resolved("ID", "Aoi")))
        val result = run(resolver, online = false)

        assertEquals(1, result.skipped)
        assertEquals(0, resolver.calls)
        assertNotNull(db.artistTable.findByIdDirect("A"))
        assertNotNull(db.artistTable.findByIdDirect("B"))
    }

    @Test
    fun failedGroupIsSkippedAndOthersContinue() = runTest {
        insertArtist("A1", "Aaa"); insertArtist("A2", "Aaa")
        insertSong("s1")
        insertArtist("B1", "Bbb")
        insertArtist("TRUTH_B", "Bbb")
        insertLink("s1", "B1")

        val resolver = FakeResolver(
            results = mapOf("Bbb" to resolved("TRUTH_B", "Bbb")),
            failures = setOf("Aaa"),
        )
        val result = run(resolver)

        assertEquals(1, result.merged)
        assertEquals(1, result.skipped)
        assertNotNull(db.artistTable.findByIdDirect("A1"))
        assertNotNull(db.artistTable.findByIdDirect("A2"))
    }

    @Test
    fun modifiedGroupNamesAreUntouchable() = runTest {
        insertArtist("A", "modified:Custom")
        insertArtist("B", "modified:Custom")

        val resolver = FakeResolver(mapOf("modified:Custom" to resolved("T", "Custom")))
        val result = run(resolver)

        assertEquals(1, result.skipped)
        assertEquals(0, resolver.calls)
        assertNotNull(db.artistTable.findByIdDirect("A"))
        assertNotNull(db.artistTable.findByIdDirect("B"))
    }

    @Test
    fun secondRunIsIdempotent() = runTest {
        insertSong("s1")
        insertArtist("TOPIC_A", "Camellia", thumbnail = "T")
        insertArtist("TRUTH_ID", "Camellia", thumbnail = "T")
        insertLink("s1", "TOPIC_A")

        val first = run(FakeResolver(mapOf("Camellia" to resolved("TRUTH_ID", "Camellia", "T"))))
        assertEquals(1, first.merged)

        val second = run(FakeResolver(mapOf("Camellia" to resolved("TRUTH_ID", "Camellia", "T"))))
        // The survivor carries the custom name: no same-name group remains
        assertEquals(0, second.groups)
        assertEquals(0, second.merged)
    }

    @Test
    fun rememberedUnchangedGroupIsSkippedWithoutNetwork() = skipUnchangedRememberedGroup()

    @Test
    fun rememberedChangedGroupIsRechecked() = recheckChangedRememberedGroup()

    @Test
    fun flaggedGroupKeepsItsRemainingComposition() = rememberRemainingFlaggedGroup()

    @Test
    fun nullImageRowIsFlaggedInConflictingGroupWhenTruthHasImage() = runTest {
        insertSong("s1")
        insertSong("s2")
        insertSong("s3")
        insertArtist("TRUTH_ID", "Ice", thumbnail = "T")
        insertArtist("ROW_B", "Ice", thumbnail = "OTHER")
        insertArtist("ROW_C", "Ice")
        insertLink("s1", "TRUTH_ID")
        insertLink("s2", "ROW_B")
        insertLink("s3", "ROW_C")

        val result = run(FakeResolver(mapOf("Ice" to resolved("TRUTH_ID", "Ice"))))

        assertEquals(0, result.merged)
        assertEquals(2, result.flagged)
        assertNotNull(db.artistTable.findByIdDirect("ROW_B"))
        assertNotNull(db.artistTable.findByIdDirect("ROW_C"))
    }

    @Test
    fun truthRowUnderADifferentNameIsPinnedAndMerged() = runTest {
        insertSong("s1")
        insertSong("s2")
        // The real channel row exists outside the same-name group, under its
        // real name: it is the truth by id, not by group membership.
        insertArtist("TRUTH_ID", "Deadmau5 Official")
        insertArtist("DUP_A", "deadmau5", thumbnail = "T")
        insertArtist("DUP_B", "deadmau5", thumbnail = "T")
        insertLink("s1", "DUP_A")
        insertLink("s2", "DUP_B")

        val result = run(FakeResolver(mapOf("deadmau5" to resolved("TRUTH_ID", "deadmau5"))))

        // Both duplicate rows merge into the out-of-group truth row...
        assertEquals(2, result.merged)
        assertNull(db.artistTable.findByIdDirect("DUP_A"))
        assertNull(db.artistTable.findByIdDirect("DUP_B"))
        assertEquals(setOf("s1", "s2"), linksOf("TRUTH_ID").map { it.songId }.toSet())
        // ...and the truth row is pinned to the canonical modified: name, so
        // downstream sweeps (StreamResolver fetch, DbCleanup) protect it.
        assertEquals(
            "modified:deadmau5",
            db.artistTable.findByIdDirect("TRUTH_ID")?.name,
        )
    }

    @Test
    fun songFallbackUnanimousWithForeignBrowseIdCreatesAndMergesIntoIt() = scenarios.songFallbackUnanimousWithForeignBrowseIdCreatesAndMergesIntoIt()

    @Test
    fun songFallbackUnanimousWithTruthRowKeepsIt() = scenarios.songFallbackUnanimousWithTruthRowKeepsIt()

    @Test
    fun songFallbackDisagreementSkipsAndRemembers() = scenarios.songFallbackDisagreementSkipsAndRemembers()

    @Test
    fun songFallbackRowWithoutCandidateSkipsAndRemembers() = scenarios.songFallbackRowWithoutCandidateSkipsAndRemembers()

    @Test
    fun songFallbackRowNullAfterAgreementSkipsAndRemembers() = scenarios.songFallbackRowNullAfterAgreementSkipsAndRemembers()

    @Test
    fun rowWithoutAnyUsableSongSkipsTheGroupAndRemembers() = scenarios.rowWithoutAnyUsableSongSkipsTheGroupAndRemembers()

    @Test
    fun songFallbackIsNotTriedWhenTheArtistSearchMatches() = scenarios.songFallbackIsNotTriedWhenTheArtistSearchMatches()

    @Test
    fun songFallbackOfflineMakesNoCalls() = scenarios.songFallbackOfflineMakesNoCalls()

    @Test
    fun songFallbackNetworkFailureIsSkippedWithoutMemory() = scenarios.songFallbackNetworkFailureIsSkippedWithoutMemory()

    @Test
    fun rememberedSongFallbackCompositionIsDeferredWithoutNetworkCalls() = scenarios.rememberedSongFallbackCompositionIsDeferredWithoutNetworkCalls()

    @Test
    fun rememberedSongFallbackFailureWithNewRowRerunsAndMerges() = scenarios.rememberedSongFallbackFailureWithNewRowRerunsAndMerges()

    @Test
    fun rememberedSongFallbackCompositionWithChangedSongsIsRejudged() = scenarios.rememberedSongFallbackCompositionWithChangedSongsIsRejudged()

    @Test
    fun primaryRememberedGroupKeepsRowsOnlySemanticsWhenSongsChange() = scenarios.primaryRememberedGroupKeepsRowsOnlySemanticsWhenSongsChange()

    @Test
    fun fallbackCompositionWithALocalRowCarriesOnlyTheYouTubeRowsSongs() = scenarios.fallbackCompositionWithALocalRowCarriesOnlyTheYouTubeRowsSongs()

    @Test
    fun songFallbackTriesAtMostThreeSongsWithNonBlankCleanedTitles() = scenarios.songFallbackTriesAtMostThreeSongsWithNonBlankCleanedTitles()

    @Test
    fun resolvedGroupRecordCarriesMergedAndFlaggedCounts() = rows.resolvedGroupRecordCarriesMergedAndFlaggedCounts()

    @Test
    fun songResolvedGroupRecordCarriesMergedCount() = rows.songResolvedGroupRecordCarriesMergedCount()

    @Test
    fun customNameGroupRecordCarriesTheCustomNameReason() = rows.customNameGroupRecordCarriesTheCustomNameReason()

    @Test
    fun offlineGroupRecordCarriesTheOfflineReason() = rows.offlineGroupRecordCarriesTheOfflineReason()

    @Test
    fun deferredGroupRecordHasNoReasonNorCounters() = rows.deferredGroupRecordHasNoReasonNorCounters()

    @Test
    fun unprovableRowRecordCarriesTheNoUnanimousReason() = rows.unprovableRowRecordCarriesTheNoUnanimousReason()

    @Test
    fun networkFailureGroupRecordCarriesTheNetworkFailureReason() = rows.networkFailureGroupRecordCarriesTheNetworkFailureReason()

    @Test
    fun runWithoutDedupableGroupsYieldsNoRecords() = rows.runWithoutDedupableGroupsYieldsNoRecords()

    @Test
    fun oneRecordPerJudgedGroupCoversEveryTerminalBranch() = rows.oneRecordPerJudgedGroupCoversEveryTerminalBranch()

}
