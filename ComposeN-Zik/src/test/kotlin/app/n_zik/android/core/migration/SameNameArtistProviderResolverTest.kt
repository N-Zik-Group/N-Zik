package app.n_zik.android.core.migration

import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.models.Thumbnail
import app.n_zik.innertube.requests.artistPage
import app.n_zik.innertube.requests.searchPage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SameNameArtistProviderResolverTest {
    @After
    fun clearMocks() {
        unmockkAll()
    }

    // ---- resolver selection (strict exact match only) ----

    private fun artistItem(name: String, browseId: String) = Innertube.ArtistItem(
        info = Innertube.Info(
            name = name,
            endpoint = NavigationEndpoint.Endpoint.Browse(browseId = browseId),
        ),
        subscribersCountText = null,
        thumbnail = null,
    )

    @Test
    fun pickExactArtistMatchReturnsTheExactNameMatchNotTheTopResult() {
        val items = listOf(
            artistItem("Camellia Official", "UC_TOP"), // the top result: not an exact match
            artistItem("camellia", "UC_EXACT"),        // case-insensitive exact match
        )

        val picked = pickExactArtistMatch(items, "Camellia")

        assertEquals("UC_EXACT", picked?.info?.endpoint?.browseId)
    }

    @Test
    fun pickExactArtistMatchReturnsNullWhenNothingMatchesExactly() {
        // Similar-but-not-exact names (homonyms, suffixed topic pages): doubt
        // -> null -> the group is skipped, never merged onto a foreign artist.
        val items = listOf(
            artistItem("Camellia Official", "UC_TOP"),
            artistItem("Camellia - Topic", "UC_TOPIC"),
            artistItem("Camellia X", "UC_OTHER"),
        )

        assertNull(pickExactArtistMatch(items, "Camellia"))
        assertNull(pickExactArtistMatch(null, "Camellia"))
    }

    @Test
    fun primaryArtistSearchAnswersNullOnAFailedResult() = runTest {
        mockInnertubeStatics()
        stubArtistSearch(Result.failure(RuntimeException("network down")))

        // A failed PRIMARY artist search answers null WITHOUT throwing: that
        // is the contract that routes the group into the song fallback — a

        // regression to propagation would silently disable the fallback on
        // flaky networks, undetected
        assertNull(InnertubeArtistSearchResolver().searchArtist("Darby"))
    }

    // ---- resolver helpers (same-song confirmation, byline, page name) ----

    private fun songItem(
        videoId: String,
        name: String,
        thumb: String?,
        authors: List<Pair<String, String>> = emptyList(),
    ) = Innertube.SongItem(
        info = Innertube.Info(
            name = name,
            endpoint = NavigationEndpoint.Endpoint.Watch(videoId = videoId),
        ),
        authors = authors.map { (name, browseId) ->
            Innertube.Info(
                name = name,
                endpoint = NavigationEndpoint.Endpoint.Browse(browseId = browseId),
            )
        },
        album = null,
        durationText = null,
        thumbnail = thumb?.let { Thumbnail(url = it, height = null, width = null) },
    )

    @Test
    fun pickConfirmedSongConfirmsByPerfectVideoIdMatch() {
        // A perfect video id match confirms even when the stored title differs
        // (the byline is still evaluated by the caller for the navigation)
        val song = song("abc123", "Some Other Stored Title", "https://i.ytimg.com/vi/abc123/mqdefault.jpg")
        val item = songItem("abc123", "Lost Hearts", "https://i.ytimg.com/vi/abc123/hqdefault.jpg")

        val match = pickConfirmedSong(song, listOf(item))

        assertEquals("abc123", match?.info?.endpoint?.videoId)
    }

    @Test
    fun pickConfirmedSongRequiresExactTitleAndSameImage() {
        val song = song("abc123", "Lost Hearts", "https://i.ytimg.com/vi/abc123/mqdefault.jpg")
        // Different video, similar-but-not-exact title, no shared image
        val nearMiss = songItem("def456", "Lost Heartss", "https://i.ytimg.com/vi/def456/mqdefault.jpg")
        // Different video, exact title (case-insensitive) but a different image
        val wrongImage = songItem("def456", "lost hearts", "https://i.ytimg.com/vi/def456/mqdefault.jpg")
        // Different video, exact title AND the full thumbnail URL is identical
        // (thumbnails are deterministic per video, so this is the same picture)
        val sameThumb = songItem("def456", "lost hearts", "https://i.ytimg.com/vi/abc123/mqdefault.jpg")

        assertNull(pickConfirmedSong(song, listOf(nearMiss)))
        assertNull(pickConfirmedSong(song, listOf(wrongImage)))
        assertNotNull(pickConfirmedSong(song, listOf(sameThumb)))
        // Never by title similarity alone
        assertNull(pickConfirmedSong(song, emptyList()))
    }

    @Test
    fun pickConfirmedSongWithNullLocalThumbnailNeedsTitleOnly() {
        // Local thumbnail null -> title + byline suffice (the byline is
        // checked by the caller); the image can no longer contradict
        val song = song("abc123", "Lost Hearts")
        val item = songItem("def456", "lost hearts", "https://i.ytimg.com/vi/def456/mqdefault.jpg")

        assertNotNull(pickConfirmedSong(song, listOf(item)))
    }

    @Test
    fun sameImageComparesTheEmbeddedVideoIdOrTheFullUrl() {
        // Same video id embedded in differently sized crops
        assertTrue(
            sameImage(
                "https://i.ytimg.com/vi/abc12345678/mqdefault.jpg",
                "https://i.ytimg.com/vi/abc12345678/maxresdefault.jpg",
            )
        )
        // Different video ids: different pictures
        assertFalse(
            sameImage(
                "https://i.ytimg.com/vi/abc12345678/mqdefault.jpg",
                "https://i.ytimg.com/vi/def12345678/mqdefault.jpg",
            )
        )
        // No embedded video id on either side: the full URLs are compared
        assertTrue(sameImage("https://example.com/img/1.jpg", "https://example.com/img/1.jpg"))
        assertFalse(sameImage("https://example.com/img/1.jpg", "https://example.com/img/2.jpg"))
        // Exactly one side embeds a video id: the full-URL comparison fires and
        // is false (the pictures are then different videos)
        assertFalse(
            sameImage(
                "https://i.ytimg.com/vi/abc12345678/mqdefault.jpg",
                "https://cdn.example.com/thumb/xyz.jpg",
            )
        )
        // A null local thumbnail is neutral; a null result thumbnail is not
        assertTrue(sameImage(null, "https://i.ytimg.com/vi/abc12345678/mqdefault.jpg"))
        assertFalse(sameImage("https://i.ytimg.com/vi/abc12345678/mqdefault.jpg", null))
    }

    @Test
    fun bylineBrowseIdRequiresAByNameEntryOfTheGroup() {
        // The byline names the group (case-insensitive): its browse id is the
        // navigation handle to the artist page
        val withGroup = songItem("abc123", "Lost Hearts", null, authors = listOf("darby" to "Z", "Other" to "W"))
        assertEquals("Z", bylineBrowseId(withGroup, "Darby"))
        // A byline that only names other artists (unattributed UGC) yields
        // no candidate
        val withoutGroup = songItem("abc123", "Lost Hearts", null, authors = listOf("Other" to "W"))
        assertNull(bylineBrowseId(withoutGroup, "Darby"))
        assertNull(bylineBrowseId(songItem("abc123", "Lost Hearts", null), "Darby"))
    }

    @Test
    fun artistPageMatchesGroupOnlyOnTheExactName() {
        // The page name is the arbiter: topic pages and homonym channels are
        // rejected, case differences are tolerated
        assertTrue(artistPageMatchesGroup("Darby", "Darby"))
        assertTrue(artistPageMatchesGroup("darby", "Darby"))
        assertFalse(artistPageMatchesGroup("Darby - Topic", "Darby"))
        assertFalse(artistPageMatchesGroup("Darby Official", "Darby"))
        assertFalse(artistPageMatchesGroup(null, "Darby"))
    }

    // ---- the real InnertubeSongTruthResolver (throw-vs-null semantics) ----

    private val truthRow = Artist(id = "ROW_A", name = "Darby")

    private val truthSong = song("abc123", "Lost Hearts", "https://i.ytimg.com/vi/abc123/mqdefault.jpg")

    /** A search result confirmed as [truthSong] (perfect video id match), whose byline names the group. */
    private fun confirmedSongItem(browseId: String) =
        songItem("abc123", "Lost Hearts", "https://i.ytimg.com/vi/abc123/mqdefault.jpg", authors = listOf("Darby" to browseId))

    private fun artistInfoPage(name: String?, thumb: String? = null) = Innertube.ArtistInfoPage(
        name = name,
        description = null,
        subscriberCountText = null,
        thumbnail = thumb?.let { Thumbnail(url = it, height = null, width = null) },
        shuffleEndpoint = null,
        radioEndpoint = null,
        songs = null,
        songsEndpoint = null,
        albums = null,
        albumsEndpoint = null,
        singles = null,
        singlesEndpoint = null,
        playlists = null,
    )

    private fun mockInnertubeStatics() {
        mockkStatic("app.n_zik.innertube.requests.SearchPageKt")
        mockkStatic("app.n_zik.innertube.requests.ArtistInfoPageKt")
    }

    private fun stubSongSearch(page: Result<Innertube.ItemsPage<Innertube.SongItem>?>) {
        coEvery {
            Innertube.searchPage<Innertube.SongItem>(
                query = any(),
                params = any(),
                fromMusicShelfRendererContent = any(),
            )
        } returns resultAnswerFor(page)
    }

    private fun stubArtistPage(result: Result<Innertube.ArtistInfoPage>) {
        coEvery { Innertube.artistPage(any()) } returns resultAnswerFor(result)
    }

    private fun stubArtistSearch(page: Result<Innertube.ItemsPage<Innertube.ArtistItem>?>) {
        coEvery {
            Innertube.searchPage<Innertube.ArtistItem>(
                query = any(),
                params = any(),
                fromMusicShelfRendererContent = any(),
            )
        } returns resultAnswerFor(page)
    }

    /** MockK's suspend-mocking support unwraps one `Result` level from a `returns` value (sugar meant for `returns Result.failure(x)` == `throws x`); since `Innertube.searchPage` / `Innertube.artistPage` themselves declare a `Result<T>?` return type, the intended value must be wrapped in one extra `Result.success(...)` layer to survive that single unwrap (same trick as VideoOrSongInfoScreenLoadOffMainTest). */
    @Suppress("UNCHECKED_CAST")
    private fun <T> resultAnswerFor(value: Result<T>): Result<T> =
        Result.success(value) as Result<T>

    @Test
    fun realResolverPropagatesAFailedSearchResult() = runTest {
        mockInnertubeStatics()
        stubSongSearch(Result.failure(RuntimeException("network down")))

        var thrown: RuntimeException? = null
        try {
            InnertubeSongTruthResolver().resolveSongs("Darby", truthRow, listOf(truthSong))
        } catch (e: RuntimeException) {
            thrown = e
        }

        // A failed search Result is a pure network failure: it PROPAGATES so
        // the group is skipped without being remembered (retried next launch)
        assertNotNull(thrown)
        assertEquals("network down", thrown?.message)
        coVerify(exactly = 0) { Innertube.artistPage(any()) }
    }

    @Test
    fun realResolverAnswersNullForAnEmptySearchPage() = runTest {
        mockInnertubeStatics()
        stubSongSearch(Result.success(Innertube.ItemsPage<Innertube.SongItem>(items = emptyList(), continuation = null)))

        // A successful page with no items is a legitimate "no candidate"
        // answer for the song: no exception, no navigation
        assertNull(InnertubeSongTruthResolver().resolveSongs("Darby", truthRow, listOf(truthSong)))
        coVerify(exactly = 0) { Innertube.artistPage(any()) }
    }

    @Test
    fun realResolverPropagatesAFailedArtistPageResult() = runTest {
        mockInnertubeStatics()
        stubSongSearch(Result.success(Innertube.ItemsPage<Innertube.SongItem>(items = listOf(confirmedSongItem("Z")), continuation = null)))
        stubArtistPage(Result.failure(RuntimeException("page down")))

        var thrown: RuntimeException? = null
        try {
            InnertubeSongTruthResolver().resolveSongs("Darby", truthRow, listOf(truthSong))
        } catch (e: RuntimeException) {
            thrown = e
        }

        // The song was confirmed and the byline was found, but the artist
        // page fetch failed: that is also a pure network failure -> PROPAGATES
        assertNotNull(thrown)
        assertEquals("page down", thrown?.message)
    }

    @Test
    fun realResolverMakesNoNetworkCallWithoutSongs() = runTest {
        mockInnertubeStatics()

        // No song to try: the row is unprovable without a single network call
        assertNull(InnertubeSongTruthResolver().resolveSongs("Darby", truthRow, emptyList()))
        coVerify(exactly = 0) {
            Innertube.searchPage<Innertube.SongItem>(query = any(), params = any(), fromMusicShelfRendererContent = any())
        }
        coVerify(exactly = 0) { Innertube.artistPage(any()) }
    }

    @Test
    fun realResolverYieldsNoCandidateWhenTheArtistPageNameDiffers() = runTest {
        mockInnertubeStatics()
        stubSongSearch(Result.success(Innertube.ItemsPage<Innertube.SongItem>(items = listOf(confirmedSongItem("Z")), continuation = null)))
        stubArtistPage(Result.success(artistInfoPage("Darby - Topic")))

        // The confirmed song's byline leads to a topic page, not the group:
        // no candidate, no exception
        assertNull(InnertubeSongTruthResolver().resolveSongs("Darby", truthRow, listOf(truthSong)))
        coVerify(exactly = 1) { Innertube.artistPage("Z") }
    }

    @Test
    fun realResolverYieldsTheArtistPageAsCandidate() = runTest {
        mockInnertubeStatics()
        stubSongSearch(Result.success(Innertube.ItemsPage<Innertube.SongItem>(items = listOf(confirmedSongItem("Z")), continuation = null)))
        stubArtistPage(Result.success(artistInfoPage("darby", "PAGE_T")))

        // The candidate carries the artist page's truth (browse id + name + image)
        val candidate = InnertubeSongTruthResolver().resolveSongs("Darby", truthRow, listOf(truthSong))

        assertEquals(resolved("Z", "darby", "PAGE_T"), candidate)
        // Query = cleaned title + group name (the title does not carry the
        // group name); params = the Song filter
        coVerify(exactly = 1) {
            Innertube.searchPage<Innertube.SongItem>(
                query = "Lost Hearts Darby",
                params = Innertube.SearchFilter.Song.value,
                fromMusicShelfRendererContent = any(),
            )
        }
    }

    @Test
    fun realResolverRetriesWithTheNextSongWhenTheFirstPageHasNoConfirmedItem() = runTest {
        mockInnertubeStatics()
        val secondSong = song("def456", "e:Darby - Live", "https://i.ytimg.com/vi/def456/mqdefault.jpg")
        // The first song's page is successful but EMPTY: it yields no candidate
        // for the first song, and the proof continues with the second one
        coEvery {
            Innertube.searchPage<Innertube.SongItem>(
                query = any(),
                params = any(),
                fromMusicShelfRendererContent = any(),
            )
        } returns resultAnswerFor(
            Result.success(Innertube.ItemsPage<Innertube.SongItem>(items = emptyList(), continuation = null))
        ) andThen resultAnswerFor(
            Result.success(
                Innertube.ItemsPage<Innertube.SongItem>(
                    items = listOf(
                        songItem(
                            "def456", "Darby - Live",
                            "https://i.ytimg.com/vi/def456/mqdefault.jpg",
                            authors = listOf("Darby" to "W"),
                        )
                    ),
                    continuation = null,
                )
            )
        )
        stubArtistPage(Result.success(artistInfoPage("Darby", "PAGE_T")))

        // The candidate comes from the SECOND song: its byline entry (browse
        // id "W") is the navigation handle, used exactly once
        val candidate = InnertubeSongTruthResolver().resolveSongs("Darby", truthRow, listOf(truthSong, secondSong))

        assertEquals(resolved("W", "Darby", "PAGE_T"), candidate)
        coVerify(exactly = 1) { Innertube.artistPage("W") }
        // Query: cleaned title + group name when the title does not carry the
        // group name (first song); cleaned title alone when it does —

        // "e:Darby - Live" cleans to "Darby - Live", which carries it.
        // Params are always the Song filter.
        coVerify(exactly = 1) {
            Innertube.searchPage<Innertube.SongItem>(
                query = "Lost Hearts Darby",
                params = Innertube.SearchFilter.Song.value,
                fromMusicShelfRendererContent = any(),
            )
        }
        coVerify(exactly = 1) {
            Innertube.searchPage<Innertube.SongItem>(
                query = "Darby - Live",
                params = Innertube.SearchFilter.Song.value,
                fromMusicShelfRendererContent = any(),
            )
        }
    }

    @Test
    fun realResolverStopsAfterTheFirstConfirmedSong() = runTest {
        mockInnertubeStatics()
        val secondSong = song("def456", "Second Song", "https://i.ytimg.com/vi/def456/mqdefault.jpg")
        stubSongSearch(
            Result.success(Innertube.ItemsPage<Innertube.SongItem>(items = listOf(confirmedSongItem("Z")), continuation = null))
        )
        stubArtistPage(Result.success(artistInfoPage("Darby")))

        val candidate = InnertubeSongTruthResolver().resolveSongs("Darby", truthRow, listOf(truthSong, secondSong))

        // The first song already yields a candidate: the second is never
        // searched, the artist page is navigated exactly once
        assertEquals(resolved("Z", "Darby"), candidate)
        coVerify(exactly = 1) {
            Innertube.searchPage<Innertube.SongItem>(query = any(), params = any(), fromMusicShelfRendererContent = any())
        }
        coVerify(exactly = 1) { Innertube.artistPage("Z") }
    }

    @Test
    fun realResolverYieldsNoCandidateWhenThePageHoldsOtherSongs() = runTest {
        mockInnertubeStatics()
        // A non-empty page, but NO item is the same song: different video id,
        // remix-style title, no shared image -> nothing is confirmed
        val remix = songItem(
            "def456", "Lost Hearts (Remix)",
            "https://i.ytimg.com/vi/def456/mqdefault.jpg",
            authors = listOf("Darby" to "Z"),
        )
        stubSongSearch(Result.success(Innertube.ItemsPage<Innertube.SongItem>(items = listOf(remix), continuation = null)))

        assertNull(InnertubeSongTruthResolver().resolveSongs("Darby", truthRow, listOf(truthSong)))
        coVerify(exactly = 0) { Innertube.artistPage(any()) }
    }

    @Test
    fun realResolverYieldsNoCandidateWhenTheBylineNamesOnlyOtherArtists() = runTest {
        mockInnertubeStatics()
        // The song IS confirmed (perfect video id match), but its byline names
        // only OTHER artists (unattributed UGC): no group-named entry -> no

        // navigation handle -> no candidate, no artist page fetch
        val otherByline = songItem(
            "abc123", "Lost Hearts",
            "https://i.ytimg.com/vi/abc123/mqdefault.jpg",
            authors = listOf("Some Other Artist" to "W"),
        )
        stubSongSearch(Result.success(Innertube.ItemsPage<Innertube.SongItem>(items = listOf(otherByline), continuation = null)))

        assertNull(InnertubeSongTruthResolver().resolveSongs("Darby", truthRow, listOf(truthSong)))
        coVerify(exactly = 0) { Innertube.artistPage(any()) }
    }

    // ---- per-group records (maintenance persistence, spec-maintenance-dialog) ----
}

internal fun resolved(id: String, name: String, thumb: String? = null) =
    ResolvedArtist(browseId = id, name = name, thumbnailUrl = thumb)

internal fun song(id: String, title: String, thumbnail: String? = null) =
    Song(id = id, title = title, durationText = null, thumbnailUrl = thumbnail, isYoutubeSong = true)
