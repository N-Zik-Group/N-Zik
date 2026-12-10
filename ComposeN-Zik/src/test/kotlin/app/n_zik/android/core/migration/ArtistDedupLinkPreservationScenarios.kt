package app.n_zik.android.core.migration

import kotlinx.coroutines.test.runTest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull

import app.n_zik.android.core.migration.ArtistDedupTestDoubles.FakeResolver

internal fun SameNameArtistDedupTest.followMovesToTruthRowWhenMergedRowIsFollowedScenario() = runTest {
    insertSong("s1")
    insertArtist("FOLLOWED_TOPIC", "Camellia", bookmarkedAt = 1234L)
    insertArtist("TRUTH_ID", "Camellia")
    insertLink("s1", "FOLLOWED_TOPIC")

    val result = run(FakeResolver(mapOf("Camellia" to resolved("TRUTH_ID", "Camellia"))))

    assertEquals(1, result.merged)
    assertEquals(1234L, db.artistTable.findByIdDirect("TRUTH_ID")?.bookmarkedAt)
}

internal fun SameNameArtistDedupTest.dislikeMovesToTruthRowWhenMergedRowIsDislikedScenario() = runTest {
    insertSong("s1")
    insertArtist("DISLIKED_ROW", "Ado", dislikedAt = 5678L)
    insertArtist("TRUTH_ID", "Ado")
    insertLink("s1", "DISLIKED_ROW")

    run(FakeResolver(mapOf("Ado" to resolved("TRUTH_ID", "Ado"))))

    assertEquals(5678L, db.artistTable.findByIdDirect("TRUTH_ID")?.dislikedAt)
}

internal fun SameNameArtistDedupTest.existingFollowOnTruthIsNotClobberedScenario() = runTest {
    insertSong("s1")
    insertArtist("TOPIC_A", "Camellia", bookmarkedAt = 111L)
    insertArtist("TRUTH_ID", "Camellia", bookmarkedAt = 999L)
    insertLink("s1", "TOPIC_A")

    run(FakeResolver(mapOf("Camellia" to resolved("TRUTH_ID", "Camellia"))))

    assertEquals(999L, db.artistTable.findByIdDirect("TRUTH_ID")?.bookmarkedAt)
}

internal fun SameNameArtistDedupTest.localArtistRowsAreNeverMergedScenario() = runTest {
    insertSong("s1")
    insertSong("s2")
    insertArtist("LOCAL_ARTIST_x1", "uma")
    insertArtist("TOPIC_A", "uma", thumbnail = "T")
    insertArtist("TRUTH_ID", "uma", thumbnail = "T")
    insertLink("s1", "LOCAL_ARTIST_x1")
    insertLink("s2", "TOPIC_A")

    val result = run(FakeResolver(mapOf("uma" to resolved("TRUTH_ID", "uma", "T"))))

    assertEquals(1, result.merged)
    assertEquals(1, result.localKept)
    // The local row keeps its id and its links
    assertNotNull(db.artistTable.findByIdDirect("LOCAL_ARTIST_x1"))
    assertEquals(setOf("s1"), linksOf("LOCAL_ARTIST_x1").map { it.songId }.toSet())
}

internal fun SameNameArtistDedupTest.onlineDuplicateWithLegacyLocalTrackKeepsItsLinksScenario() = runTest {
    insertSong("local:42")
    insertArtist("TOPIC_A", "uma", thumbnail = "T")
    insertArtist("TRUTH_ID", "uma", thumbnail = "T")
    insertLink("local:42", "TOPIC_A")

    val result = run(FakeResolver(mapOf("uma" to resolved("TRUTH_ID", "uma", "T"))))

    assertEquals(0, result.merged)
    assertNotNull(db.artistTable.findByIdDirect("TOPIC_A"))
    assertEquals(setOf("local:42"), linksOf("TOPIC_A").map { it.songId }.toSet())
}
