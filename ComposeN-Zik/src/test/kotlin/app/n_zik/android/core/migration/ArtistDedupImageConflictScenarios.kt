package app.n_zik.android.core.migration

import kotlinx.coroutines.test.runTest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull

import app.n_zik.android.core.migration.ArtistDedupTestDoubles.FakeResolver

internal fun SameNameArtistDedupTest.identicalStoredImagesAreMergedEvenWhenSearchThumbDiffersScenario() = runTest {
    insertSong("s1")
    insertSong("s2")
    insertArtist("ROW_A", "Camellia", thumbnail = "STORED")
    insertArtist("ROW_B", "Camellia", thumbnail = "STORED")
    insertLink("s1", "ROW_A")
    insertLink("s2", "ROW_B")

    // The search thumbnail is a differently cropped photo of the SAME
    // artist: it must not flag rows that share the stored picture

    // (device false positive, capture 2026-09-26).
    val result = run(
        FakeResolver(mapOf("Camellia" to resolved("TRUTH_ID", "Camellia", "SEARCH_THUMB")))
    )

    assertEquals(2, result.merged)
    assertEquals(0, result.flagged)
    assertNull(db.artistTable.findByIdDirect("ROW_A"))
    assertNull(db.artistTable.findByIdDirect("ROW_B"))
    assertEquals(setOf("s1", "s2"), linksOf("TRUTH_ID").map { it.songId }.toSet())
}

internal fun SameNameArtistDedupTest.truthRowImageIsTheReferenceScenario() = runTest {
    insertSong("s1")
    insertSong("s2")
    insertArtist("MATCHES_TRUTH", "Getty", thumbnail = "T")
    insertArtist("DIFFERS_FROM_TRUTH", "Getty", thumbnail = "OTHER")
    insertArtist("TRUTH_ID", "Getty", thumbnail = "T")
    insertLink("s1", "MATCHES_TRUTH")
    insertLink("s2", "DIFFERS_FROM_TRUTH")

    val result = run(
        FakeResolver(mapOf("Getty" to resolved("TRUTH_ID", "Getty", "SEARCH_THUMB")))
    )

    // The truth row carries a picture: it is the reference
    assertEquals(1, result.merged)
    assertEquals(1, result.flagged)
    assertNull(db.artistTable.findByIdDirect("MATCHES_TRUTH"))
    // The homonym suspect stays, with its own link
    assertNotNull(db.artistTable.findByIdDirect("DIFFERS_FROM_TRUTH"))
    assertEquals(setOf("s2"), linksOf("DIFFERS_FROM_TRUTH").map { it.songId }.toSet())
}

internal fun SameNameArtistDedupTest.majorityImageMergedMinorityFlaggedScenario() = runTest {
    insertSong("s1")
    insertSong("s2")
    insertSong("s3")
    insertArtist("ROW_A", "Getty", thumbnail = "T")
    insertArtist("ROW_B", "Getty", thumbnail = "T")
    insertArtist("ROW_C", "Getty", thumbnail = "OTHER")
    insertLink("s1", "ROW_A")
    insertLink("s2", "ROW_B")
    insertLink("s3", "ROW_C")

    // Truth row is newly created: the strict-majority picture is the reference
    val result = run(
        FakeResolver(mapOf("Getty" to resolved("TRUTH_ID", "Getty", "SEARCH_THUMB")))
    )

    assertEquals(2, result.merged)
    assertEquals(1, result.flagged)
    assertNull(db.artistTable.findByIdDirect("ROW_A"))
    assertNull(db.artistTable.findByIdDirect("ROW_B"))
    assertNotNull(db.artistTable.findByIdDirect("ROW_C"))
}

internal fun SameNameArtistDedupTest.tiedDifferentImagesAreAllFlaggedScenario() = runTest {
    insertSong("s1")
    insertSong("s2")
    insertArtist("IMG_A", "Getty", thumbnail = "T")
    insertArtist("IMG_B", "Getty", thumbnail = "OTHER")
    insertLink("s1", "IMG_A")
    insertLink("s2", "IMG_B")

    // No truth row, two different pictures, no strict majority: doubt
    val result = run(
        FakeResolver(mapOf("Getty" to resolved("TRUTH_ID", "Getty", "SEARCH_THUMB")))
    )

    assertEquals(0, result.merged)
    assertEquals(2, result.flagged)
    assertNotNull(db.artistTable.findByIdDirect("IMG_A"))
    assertNotNull(db.artistTable.findByIdDirect("IMG_B"))
    assertEquals(setOf("s1"), linksOf("IMG_A").map { it.songId }.toSet())
    assertEquals(setOf("s2"), linksOf("IMG_B").map { it.songId }.toSet())
}

internal fun SameNameArtistDedupTest.nullImageInConflictingGroupIsFlaggedScenario() = runTest {
    insertSong("s1")
    insertSong("s2")
    insertSong("s3")
    insertArtist("ROW_A", "Ice", thumbnail = "T")
    insertArtist("ROW_B", "Ice", thumbnail = "OTHER")
    insertArtist("ROW_C", "Ice")
    insertLink("s1", "ROW_A")
    insertLink("s2", "ROW_B")
    insertLink("s3", "ROW_C")

    // Two different pictures plus one row without any: doubt for everyone
    val result = run(
        FakeResolver(mapOf("Ice" to resolved("TRUTH_ID", "Ice", "SEARCH_THUMB")))
    )

    assertEquals(0, result.merged)
    assertEquals(3, result.flagged)
    assertNotNull(db.artistTable.findByIdDirect("ROW_C"))
    assertEquals(setOf("s3"), linksOf("ROW_C").map { it.songId }.toSet())
}

internal fun SameNameArtistDedupTest.rowWithoutImageIsMergedAnywayScenario() = runTest {
    insertSong("s1")
    insertSong("s2")
    insertArtist("NO_IMG", "Aoi")
    insertArtist("TRUTH_ID", "Aoi", thumbnail = "T")
    insertLink("s1", "NO_IMG")
    insertLink("s2", "TRUTH_ID")

    // The truth row carries a picture, the row does not: no contradicting
    // evidence, the row is neutral and merges
    val result = run(FakeResolver(mapOf("Aoi" to resolved("TRUTH_ID", "Aoi", "T"))))

    assertEquals(1, result.merged)
    assertEquals(0, result.flagged)
    assertNull(db.artistTable.findByIdDirect("NO_IMG"))
}
