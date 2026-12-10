package app.n_zik.android.core.migration

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull

import app.n_zik.android.core.migration.ArtistDedupTestDoubles.FakeResolver
import app.n_zik.android.core.migration.ArtistDedupTestDoubles.FakeSkipStore

internal fun SameNameArtistDedupTest.skipUnchangedRememberedGroup() = runTest {
    insertSong("s1")
    insertSong("s2")
    insertArtist("IMG_A", "Getty", thumbnail = "T")
    insertArtist("IMG_B", "Getty", thumbnail = "OTHER")
    insertLink("s1", "IMG_A")
    insertLink("s2", "IMG_B")

    // Last launch judged this exact composition (by the primary search:
    // rows only) and flagged its rows
    val store = FakeSkipStore(mapOf("Getty" to RememberedComposition(setOf("IMG_A", "IMG_B"))))
    val resolver = FakeResolver(mapOf("Getty" to resolved("TRUTH_ID", "Getty", "SEARCH_THUMB")))
    val result = run(resolver, skipStore = store)

    // Composition unchanged since the verdict: no search, no merge
    assertEquals(1, result.deferred)
    assertEquals(0, result.resolved)
    assertEquals(0, result.merged)
    assertEquals(0, resolver.calls)
    assertNotNull(db.artistTable.findByIdDirect("IMG_A"))
    assertNotNull(db.artistTable.findByIdDirect("IMG_B"))
}

internal fun SameNameArtistDedupTest.recheckChangedRememberedGroup() = runTest {
    insertSong("s1")
    insertArtist("ROW_A", "Getty", thumbnail = "T")
    insertArtist("ROW_B", "Getty", thumbnail = "T")
    insertLink("s1", "ROW_A")

    // Remembered with only ROW_A; ROW_B appeared since
    val store = FakeSkipStore(mapOf("Getty" to RememberedComposition(setOf("ROW_A"))))
    val resolver = FakeResolver(mapOf("Getty" to resolved("ROW_A", "Getty", "SEARCH_THUMB")))
    val result = run(resolver, skipStore = store)

    // The composition changed: the group is searched again and resolved
    assertEquals(0, result.deferred)
    assertEquals(1, result.resolved)
    assertEquals(1, result.merged)
    assertNull(db.artistTable.findByIdDirect("ROW_B"))
    // Fully resolved: the entry is forgotten
    assertNull(store.memory["Getty"])
}

internal fun SameNameArtistDedupTest.rememberRemainingFlaggedGroup() = runTest {
    insertSong("s1")
    insertSong("s2")
    insertArtist("ROW_A", "Ice", thumbnail = "T")
    insertArtist("ROW_B", "Ice", thumbnail = "OTHER")
    insertLink("s1", "ROW_A")
    insertLink("s2", "ROW_B")

    val store = FakeSkipStore()
    val result = run(
        FakeResolver(mapOf("Ice" to resolved("TRUTH_ID", "Ice", "SEARCH_THUMB"))),
        skipStore = store,
    )

    // Tie: both rows stay, and their composition is remembered so the next
    // launch skips the network search (primary verdict: rows only)
    assertEquals(2, result.flagged)
    assertEquals(0, result.merged)
    assertEquals(RememberedComposition(setOf("ROW_A", "ROW_B")), store.memory["Ice"])
}
