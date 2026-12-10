package app.n_zik.android.core.migration

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull

import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.migration.ArtistDedupTestDoubles.FakeResolver
import app.n_zik.android.core.migration.ArtistDedupTestDoubles.FakeSkipStore
import app.n_zik.android.core.migration.ArtistDedupTestDoubles.FakeSongTruthResolver
import app.n_zik.android.models.Song

internal class ArtistDedupSongFallbackScenarios(
    private val db: DatabaseInitializer,
    private val rows: ArtistDedupTestRows,
) {
    fun songFallbackUnanimousWithForeignBrowseIdCreatesAndMergesIntoIt() = runTest {
        // Titled songs (not placeholders, whose blank title would be filtered
        // out): the per-row hand-off to the resolver is observable below
        db.songTable.upsert(Song(id = "s1", title = "Song One", durationText = null, thumbnailUrl = null))
        db.songTable.upsert(Song(id = "s2", title = "Song Two", durationText = null, thumbnailUrl = null))
        rows.insertArtist("ROW_A", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_B", "Darby", thumbnail = "T")
        rows.insertLink("s1", "ROW_A")
        rows.insertLink("s2", "ROW_B")

        // The unanimous truth is a THIRD browse id, outside the group's rows:
        // the canonical row is created and both rows merge into it.
        val songResolver = FakeSongTruthResolver(
            mapOf(
                "ROW_A" to resolved("Z", "Darby", "PAGE_T"),
                "ROW_B" to resolved("Z", "Darby", "PAGE_T"),
            )
        )
        val result = rows.run(FakeResolver(emptyMap()), songResolver)

        assertEquals(1, result.songResolved)
        assertEquals(0, result.resolved)
        assertEquals(2, result.merged)
        assertNull(db.artistTable.findByIdDirect("ROW_A"))
        assertNull(db.artistTable.findByIdDirect("ROW_B"))
        val canonical = db.artistTable.findByIdDirect("Z")
        assertNotNull(canonical)
        assertEquals("modified:Darby", canonical?.name)
        assertEquals("PAGE_T", canonical?.thumbnailUrl)
        assertEquals(setOf("s1", "s2"), rows.linksOf("Z").map { it.songId }.toSet())
        // Every row was proven with ITS OWN songs only, a regression that
        // proved every row with the first row's songs cannot pass
        assertEquals(listOf("s1"), songResolver.requestedSongs["ROW_A"])
        assertEquals(listOf("s2"), songResolver.requestedSongs["ROW_B"])
        assertEquals(listOf("ROW_A", "ROW_B"), songResolver.calls)
    }

    fun songFallbackUnanimousWithTruthRowKeepsIt() = runTest {
        rows.insertSong("s1")
        rows.insertSong("s2")
        rows.insertArtist("ROW_A", "Eagle", thumbnail = "T")
        rows.insertArtist("ROW_B", "Eagle", thumbnail = "T")
        rows.insertLink("s1", "ROW_A")
        rows.insertLink("s2", "ROW_B")

        // The unanimous browse id IS one of the rows: that row is kept as
        // truth (pinned), the other merges into it.
        val songResolver = FakeSongTruthResolver(
            mapOf(
                "ROW_A" to resolved("ROW_B", "Eagle"),
                "ROW_B" to resolved("ROW_B", "Eagle"),
            )
        )
        val result = rows.run(FakeResolver(emptyMap()), songResolver)

        assertEquals(0, result.resolved)
        assertEquals(1, result.songResolved)
        assertEquals(1, result.merged)
        assertNull(db.artistTable.findByIdDirect("ROW_A"))
        assertNotNull(db.artistTable.findByIdDirect("ROW_B"))
        assertEquals("modified:Eagle", db.artistTable.findByIdDirect("ROW_B")?.name)
        assertEquals(setOf("s1", "s2"), rows.linksOf("ROW_B").map { it.songId }.toSet())
    }

    fun songFallbackDisagreementSkipsAndRemembers() = runTest {
        rows.insertSong("s1")
        rows.insertSong("s2")
        rows.insertSong("s3")
        rows.insertArtist("ROW_A", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_B", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_C", "Darby", thumbnail = "T")
        rows.insertLink("s1", "ROW_A")
        rows.insertLink("s2", "ROW_B")
        rows.insertLink("s3", "ROW_C")

        // Homonyms: the second row's songs point to a DIFFERENT artist page
        val songResolver = FakeSongTruthResolver(
            mapOf(
                "ROW_A" to resolved("Z", "Darby"),
                "ROW_B" to resolved("W", "Darby"),
                "ROW_C" to resolved("Z", "Darby"),
            )
        )
        val store = FakeSkipStore()
        val result = rows.run(FakeResolver(emptyMap()), songResolver, skipStore = store)

        // Disagreement: nothing moves, nothing merges, the composition is
        // remembered so the next launch skips the group without network
        assertEquals(0, result.merged)
        assertEquals(0, result.songResolved)
        assertEquals(1, result.skipped)
        assertNotNull(db.artistTable.findByIdDirect("ROW_A"))
        assertNotNull(db.artistTable.findByIdDirect("ROW_B"))
        assertNotNull(db.artistTable.findByIdDirect("ROW_C"))
        assertEquals(setOf("s1"), rows.linksOf("ROW_A").map { it.songId }.toSet())
        assertEquals(setOf("s2"), rows.linksOf("ROW_B").map { it.songId }.toSet())
        assertEquals(setOf("s3"), rows.linksOf("ROW_C").map { it.songId }.toSet())
        // Fallback verdict: rows + selected songs (the placeholder songs are
        // filtered out, so the selection is empty)
        assertEquals(RememberedComposition(setOf("ROW_A", "ROW_B", "ROW_C"), emptySet()), store.memory["Darby"])
        // The rows are proven one by one: once ROW_B disagrees with ROW_A, the
        // proof stops and ROW_C's songs never reach the resolver
        assertEquals(listOf("ROW_A", "ROW_B"), songResolver.calls)
    }

    fun songFallbackRowWithoutCandidateSkipsAndRemembers() = runTest {
        rows.insertSong("s1")
        rows.insertSong("s2")
        rows.insertArtist("ROW_A", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_B", "Darby", thumbnail = "T")
        rows.insertLink("s1", "ROW_A")
        rows.insertLink("s2", "ROW_B")

        // ROW_B's songs are unattributed UGC (no byline entry names the group)
        // -> no candidate for that row -> the whole group is skipped
        val songResolver = FakeSongTruthResolver(mapOf("ROW_A" to resolved("Z", "Darby")))
        val store = FakeSkipStore()
        val result = rows.run(FakeResolver(emptyMap()), songResolver, skipStore = store)

        assertEquals(0, result.merged)
        assertEquals(0, result.songResolved)
        assertEquals(1, result.skipped)
        assertNotNull(db.artistTable.findByIdDirect("ROW_A"))
        assertNotNull(db.artistTable.findByIdDirect("ROW_B"))
        // Fallback verdict: rows + selected songs (the placeholder songs are
        // filtered out, so the selection is empty)
        assertEquals(RememberedComposition(setOf("ROW_A", "ROW_B"), emptySet()), store.memory["Darby"])
    }

    fun songFallbackRowNullAfterAgreementSkipsAndRemembers() = runTest {
        rows.insertSong("s1")
        rows.insertSong("s2")
        rows.insertSong("s3")
        rows.insertArtist("ROW_A", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_B", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_C", "Darby", thumbnail = "T")
        rows.insertLink("s1", "ROW_A")
        rows.insertLink("s2", "ROW_B")
        rows.insertLink("s3", "ROW_C")

        // A and B agree on the same browse id; C's songs are unattributed UGC
        // -> no candidate for C -> the whole group is skipped
        val songResolver = FakeSongTruthResolver(
            mapOf(
                "ROW_A" to resolved("Z", "Darby"),
                "ROW_B" to resolved("Z", "Darby"),
            )
        )
        val store = FakeSkipStore()
        val result = rows.run(FakeResolver(emptyMap()), songResolver, skipStore = store)

        assertEquals(0, result.merged)
        assertEquals(0, result.songResolved)
        assertEquals(1, result.skipped)
        // All three rows reached the resolver: unlike the disagreement shape
        // (which breaks at the disagreeing row), C is resolved (to null)

        // before the loop stops
        assertEquals(listOf("ROW_A", "ROW_B", "ROW_C"), songResolver.calls)
        assertEquals(
            RememberedComposition(setOf("ROW_A", "ROW_B", "ROW_C"), emptySet()),
            store.memory["Darby"],
        )
    }

    fun rowWithoutAnyUsableSongSkipsTheGroupAndRemembers() = runTest {
        // Neither row is linked to any song: ROW_A's fallback list is empty,
        // it can never be proven, and the whole group is skipped with its

        // composition remembered
        rows.insertArtist("ROW_A", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_B", "Darby", thumbnail = "T")

        val songResolver = FakeSongTruthResolver(mapOf("ROW_B" to resolved("Z", "Darby")))
        val store = FakeSkipStore()
        val result = rows.run(FakeResolver(emptyMap()), songResolver, skipStore = store)

        assertEquals(0, result.merged)
        assertEquals(0, result.songResolved)
        assertEquals(1, result.skipped)
        assertNotNull(db.artistTable.findByIdDirect("ROW_A"))
        assertNotNull(db.artistTable.findByIdDirect("ROW_B"))
        // Fallback verdict: rows + selected songs (the placeholder songs are
        // filtered out, so the selection is empty)
        assertEquals(RememberedComposition(setOf("ROW_A", "ROW_B"), emptySet()), store.memory["Darby"])
    }

    fun songFallbackIsNotTriedWhenTheArtistSearchMatches() = runTest {
        rows.insertSong("s1")
        rows.insertSong("s2")
        rows.insertArtist("ROW_A", "Aoi", thumbnail = "T")
        rows.insertArtist("ROW_B", "Aoi", thumbnail = "T")
        rows.insertLink("s1", "ROW_A")
        rows.insertLink("s2", "ROW_B")

        val songResolver = FakeSongTruthResolver(mapOf("ROW_A" to resolved("Z", "Aoi")))
        val result = rows.run(FakeResolver(mapOf("Aoi" to resolved("ROW_A", "Aoi", "T"))), songResolver)

        // The primary resolver is the arbiter: the fallback never runs
        assertEquals(1, result.resolved)
        assertEquals(0, result.songResolved)
        assertEquals(0, songResolver.calls.size)
    }

    fun songFallbackOfflineMakesNoCalls() = runTest {
        rows.insertArtist("ROW_A", "Darby")
        rows.insertArtist("ROW_B", "Darby")

        val songResolver = FakeSongTruthResolver(mapOf("ROW_A" to resolved("Z", "Darby")))
        val result = rows.run(FakeResolver(emptyMap()), songResolver, online = false)

        assertEquals(1, result.skipped)
        assertEquals(0, result.songResolved)
        assertEquals(0, songResolver.calls.size)
    }

    fun songFallbackNetworkFailureIsSkippedWithoutMemory() = runTest {
        rows.insertSong("s1")
        rows.insertSong("s2")
        rows.insertArtist("ROW_A", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_B", "Darby", thumbnail = "T")
        rows.insertLink("s1", "ROW_A")
        rows.insertLink("s2", "ROW_B")

        // A pure network failure is skipped WITHOUT being remembered: the
        // group retries on the next launch (no entry in the skip store)
        val songResolver = FakeSongTruthResolver(
            candidates = mapOf("ROW_A" to resolved("Z", "Darby")),
            failures = setOf("ROW_B"),
        )
        val store = FakeSkipStore()
        val result = rows.run(FakeResolver(emptyMap()), songResolver, skipStore = store)

        assertEquals(1, result.skipped)
        assertEquals(0, result.songResolved)
        assertNull(store.memory["Darby"])
        assertNotNull(db.artistTable.findByIdDirect("ROW_A"))
        assertNotNull(db.artistTable.findByIdDirect("ROW_B"))
    }

    fun rememberedSongFallbackCompositionIsDeferredWithoutNetworkCalls() = runTest {
        // Titled songs: the fallback selection picks them up, so the
        // remembered songs (non-empty) actually participate in the comparison
        db.songTable.upsert(Song(id = "s1", title = "Song One", durationText = null, thumbnailUrl = null))
        db.songTable.upsert(Song(id = "s2", title = "Song Two", durationText = null, thumbnailUrl = null))
        rows.insertArtist("ROW_A", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_B", "Darby", thumbnail = "T")
        rows.insertLink("s1", "ROW_A")
        rows.insertLink("s2", "ROW_B")

        // A previous launch judged this group by the fallback and remembered
        // the rows + the selected songs, both parts are unchanged: the

        // songs are not re-searched
        val store = FakeSkipStore(
            mapOf("Darby" to RememberedComposition(setOf("ROW_A", "ROW_B"), setOf("s1", "s2")))
        )
        val songResolver = FakeSongTruthResolver(mapOf("ROW_A" to resolved("Z", "Darby")))
        val result = rows.run(FakeResolver(emptyMap()), songResolver, skipStore = store)

        assertEquals(1, result.deferred)
        assertEquals(0, result.skipped)
        assertEquals(0, result.songResolved)
        assertEquals(0, songResolver.calls.size)
    }

    fun rememberedSongFallbackFailureWithNewRowRerunsAndMerges() = runTest {
        // ROW_C appeared since the previous verdict (no songs in the old
        // selection): the composition changed, so the fallback runs again -

        // and this time the rows agree
        val store = FakeSkipStore(mapOf("Darby" to RememberedComposition(setOf("ROW_A", "ROW_B"), emptySet())))
        rows.insertArtist("ROW_A", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_B", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_C", "Darby", thumbnail = "T")

        val songResolver = FakeSongTruthResolver(
            mapOf(
                "ROW_A" to resolved("Z", "Darby"),
                "ROW_B" to resolved("Z", "Darby"),
                "ROW_C" to resolved("Z", "Darby"),
            )
        )
        val result = rows.run(FakeResolver(emptyMap()), songResolver, skipStore = store)

        assertEquals(0, result.deferred)
        assertEquals(1, result.songResolved)
        assertEquals(3, result.merged)
        assertNull(db.artistTable.findByIdDirect("ROW_A"))
        assertNull(db.artistTable.findByIdDirect("ROW_B"))
        assertNull(db.artistTable.findByIdDirect("ROW_C"))
        assertNotNull(db.artistTable.findByIdDirect("Z"))
        // Fully resolved: the remembered entry is forgotten
        assertNull(store.memory["Darby"])
    }

    fun rememberedSongFallbackCompositionWithChangedSongsIsRejudged() = runTest {
        // A previous launch judged this group by the fallback and remembered
        // the rows + the selected songs. The rows are unchanged but the

        // selection changed (ROW_A's first qualifying song is a different one
        // now): new evidence -> the fallback runs again
        db.songTable.upsert(Song(id = "NEW_SONG", title = "New First Song", durationText = null, thumbnailUrl = null))
        db.songTable.upsert(Song(id = "s2", title = "Song Two", durationText = null, thumbnailUrl = null))
        rows.insertArtist("ROW_A", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_B", "Darby", thumbnail = "T")
        rows.insertLink("NEW_SONG", "ROW_A")
        rows.insertLink("s2", "ROW_B")

        val store = FakeSkipStore(
            mapOf("Darby" to RememberedComposition(setOf("ROW_A", "ROW_B"), setOf("OLD_SONG", "s2")))
        )
        val songResolver = FakeSongTruthResolver(
            mapOf(
                "ROW_A" to resolved("Z", "Darby"),
                "ROW_B" to resolved("Z", "Darby"),
            )
        )
        val result = rows.run(FakeResolver(emptyMap()), songResolver, skipStore = store)

        // Not deferred: the selected songs changed, the fallback re-runs and
        // the rows agree -> merged
        assertEquals(0, result.deferred)
        assertEquals(1, result.songResolved)
        assertEquals(2, result.merged)
        assertEquals(listOf("ROW_A", "ROW_B"), songResolver.calls)
        assertNull(db.artistTable.findByIdDirect("ROW_A"))
        assertNull(db.artistTable.findByIdDirect("ROW_B"))
        // Fully resolved: the remembered entry is forgotten
        assertNull(store.memory["Darby"])
    }

    fun primaryRememberedGroupKeepsRowsOnlySemanticsWhenSongsChange() = runTest {
        // A group judged by the PRIMARY artist search remembers rows only
        // (songs == null): a changed song selection is not new evidence for

        // that verdict -> still deferred, no re-search
        db.songTable.upsert(Song(id = "NEW_SONG", title = "New First Song", durationText = null, thumbnailUrl = null))
        rows.insertArtist("ROW_A", "Getty", thumbnail = "T")
        rows.insertArtist("ROW_B", "Getty", thumbnail = "T")
        rows.insertLink("NEW_SONG", "ROW_A")

        val store = FakeSkipStore(mapOf("Getty" to RememberedComposition(setOf("ROW_A", "ROW_B"))))
        val resolver = FakeResolver(mapOf("Getty" to resolved("TRUTH_ID", "Getty", "SEARCH_THUMB")))
        val result = rows.run(resolver, skipStore = store)

        assertEquals(1, result.deferred)
        assertEquals(0, result.resolved)
        assertEquals(0, resolver.calls)
        assertNotNull(db.artistTable.findByIdDirect("ROW_A"))
        assertNotNull(db.artistTable.findByIdDirect("ROW_B"))
    }

    fun fallbackCompositionWithALocalRowCarriesOnlyTheYouTubeRowsSongs() = runTest {
        // Titled songs: the local row's song must NOT leak into the remembered
        // songs (the songs part tracks the YouTube rows only), while the local

        // row IS part of the rows part
        db.songTable.upsert(Song(id = "LOCAL_SONG", title = "Local Song", durationText = null, thumbnailUrl = null))
        db.songTable.upsert(Song(id = "s1", title = "Song One", durationText = null, thumbnailUrl = null))
        db.songTable.upsert(Song(id = "s2", title = "Song Two", durationText = null, thumbnailUrl = null))
        rows.insertArtist("LOCAL_ARTIST_x1", "uma")
        rows.insertArtist("ROW_A", "uma", thumbnail = "T")
        rows.insertArtist("ROW_B", "uma", thumbnail = "T")
        rows.insertLink("LOCAL_SONG", "LOCAL_ARTIST_x1")
        rows.insertLink("s1", "ROW_A")
        rows.insertLink("s2", "ROW_B")

        val store = FakeSkipStore()
        val songResolver = FakeSongTruthResolver(emptyMap())
        val first = rows.run(FakeResolver(emptyMap()), songResolver, skipStore = store)

        // Fallback verdict: rows = ALL rows (the local one included), songs =
        // the YouTube rows' selected songs only, LOCAL_SONG is not in it
        assertEquals(1, first.skipped)
        assertEquals(1, first.localKept)
        assertEquals(
            RememberedComposition(setOf("LOCAL_ARTIST_x1", "ROW_A", "ROW_B"), setOf("s1", "s2")),
            store.memory["uma"],
        )

        // Second run, unchanged composition: deferred, with zero new
        // song-truth-resolver calls (pins the split at BOTH the remember site

        // and the defer check)
        val callsAfterFirstRun = songResolver.calls.size
        val second = rows.run(FakeResolver(emptyMap()), songResolver, skipStore = store)
        assertEquals(1, second.deferred)
        assertEquals(0, second.skipped)
        assertEquals(0, second.songResolved)
        assertEquals(callsAfterFirstRun, songResolver.calls.size)
    }

    fun songFallbackTriesAtMostThreeSongsWithNonBlankCleanedTitles() = runTest {
        rows.insertArtist("ROW_A", "Darby", thumbnail = "T")
        rows.insertArtist("ROW_B", "Darby", thumbnail = "T")
        // The filter is the non-blank CLEANED title only, the isYoutubeSong
        // flag (never true in production) must not exclude songs: LOCAL_1 is

        // a non-YouTube-source song and still reaches the resolver. The
        // blank-title and prefix-only titles are filtered (both clean to ""),

        // and the cap of 3 in Song.ROWID order drops YT3.
        db.songTable.upsert(Song(id = "LOCAL_1", title = "Local", durationText = null, thumbnailUrl = null))
        db.songTable.upsert(Song(id = "YT_BLANK", title = "   ", durationText = null, thumbnailUrl = null))
        db.songTable.upsert(Song(id = "E_PREFIX_ONLY", title = "e:", durationText = null, thumbnailUrl = null))
        db.songTable.upsert(Song(id = "YT1", title = "Song One", durationText = null, thumbnailUrl = null))
        db.songTable.upsert(Song(id = "YT2", title = "Song Two", durationText = null, thumbnailUrl = null))
        db.songTable.upsert(Song(id = "YT3", title = "Song Three", durationText = null, thumbnailUrl = null))
        rows.insertLink("LOCAL_1", "ROW_A")
        rows.insertLink("YT_BLANK", "ROW_A")
        rows.insertLink("E_PREFIX_ONLY", "ROW_A")
        rows.insertLink("YT1", "ROW_A")
        rows.insertLink("YT2", "ROW_A")
        rows.insertLink("YT3", "ROW_A")

        val songResolver = FakeSongTruthResolver(emptyMap())
        rows.run(FakeResolver(emptyMap()), songResolver)

        // Song.ROWID order kept, blank/prefix-only cleaned titles filtered out,
        // non-YouTube-source songs included, capped at 3
        assertEquals(listOf("LOCAL_1", "YT1", "YT2"), songResolver.requestedSongs["ROW_A"])
        // ROW_A yields no candidate, so the proof stops: ROW_B's songs are
        // never even fetched for the resolver
        assertNull(songResolver.requestedSongs["ROW_B"])
    }
}
