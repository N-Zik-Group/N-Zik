package app.n_zik.android.components.dialog.song

import android.content.Context
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.appContext
import app.n_zik.android.core.database.AlbumTable
import app.n_zik.android.core.database.ArtistTable
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.database.FormatTable
import app.n_zik.android.core.database.LyricsTable
import app.n_zik.android.core.database.SongAlbumMapTable
import app.n_zik.android.core.database.SongArtistMapTable
import app.n_zik.android.core.database.SongTable
import app.n_zik.android.extensions.audiobar.utils.WaveformExtractor
import app.n_zik.android.playback.services.PlayerServiceModern
import androidx.media3.datasource.cache.Cache
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.ArtistConjunctions
import app.n_zik.innertube.requests.song
import app.n_zik.innertube.models.NavigationEndpoint
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Executor

/**
 * Composition tests for [runSongUpdate] - the extracted body of the song
 * « Update » dialog confirm action (fetch gate, checkbox-to-field wiring,
 * channel-anchored resolution, artist-link reconcile, stored-row rewrite,
 * cache gate, done toast).
 *
 * Pattern follows [app.n_zik.android.core.database.DatabaseUpsertChannelIdentityTest]:
 * [Database] is object-mocked with stubbed tables, the lazy Room initializer
 * is kept out of the JVM, and [Database.asyncTransaction] runs its block
 * inline on a stubbed transaction executor. [runBlocking] is used because
 * [runSongUpdate] is suspend and the JVM test has no dispatcher to await on.
 */
class RunSongUpdateTest {

    private val songTable = mockk<SongTable>(relaxed = true)
    private val artistTable = mockk<ArtistTable>(relaxed = true)
    private val mapTable = mockk<SongArtistMapTable>(relaxed = true)
    private val formatTable = mockk<FormatTable>(relaxed = true)
    private val albumMapTable = mockk<SongAlbumMapTable>(relaxed = true)
    private val albumTable = mockk<AlbumTable>(relaxed = true)
    private val lyricsTable = mockk<LyricsTable>(relaxed = true)
    private val internal = mockk<DatabaseInitializer>(relaxed = true)

    private val cache = mockk<Cache>(relaxed = true)
    private val downloadCache = mockk<Cache>(relaxed = true)
    private val binder = mockk<PlayerServiceModern.Binder>()

    private val conjunctionsBackup = ArtistConjunctions.conjunctions

    /** A 5-field snapshot, as produced by `MediaItem.asSong` in the player menu. */
    private val entry = Song(
        id = "video_00001",
        title = "Snapshot title",
        artistsText = "Snapshot artist",
        durationText = null,
        thumbnailUrl = null
    )

    /** The full stored row (the values out-of-snapshot fields must keep). */
    private val storedRow = Song(
        id = "video_00001",
        title = "Stored title",
        artistsText = "Stored artist",
        durationText = "3:00",
        thumbnailUrl = "https://stored/thumb",
        likedAt = 123L,
        totalPlayTimeMs = 4567L,
        position = 4,
        isYoutubeSong = true
    )

    @Before
    fun setup() {
        mockkStatic("app.n_zik.android.utils.ProfilePreferencesKt")
        every { getActiveProfile(any()) } returns "active"
        mockkObject(Database)
        every { Database.songTable } returns songTable
        every { Database.artistTable } returns artistTable
        every { Database.songArtistMapTable } returns mapTable
        every { Database.formatTable } returns formatTable
        every { Database.songAlbumMapTable } returns albumMapTable
        every { Database.albumTable } returns albumTable
        every { Database.lyricsTable } returns lyricsTable

        // asyncTransaction runs its block on the Room transactionExecutor: keep
        // the real (lazy) Room database out of the JVM and run the block inline.
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns internal
        every { internal.transactionExecutor } returns Executor { it.run() }

        // Innertube.song is a top-level suspend extension (requests/Queue.kt).
        mockkStatic("app.n_zik.innertube.requests.QueueKt")
        mockkStatic("app.n_zik.android.components.dialog.song.SongUpdateVideoAuthorKt")
        coEvery { withVideoAuthorFallback(any(), any(), any(), any(), any()) } coAnswers {
            secondArg<Innertube.SongItem?>()
        }
        // Default: fetch yields nothing. A test that accidentally triggers a
        // fetch then degrades to "fetch failed" and fails its coVerify count.
        runBlocking {
            coEvery { Innertube.song(any()) } returns null
        }

        mockkObject(SongUpdateCoverReset)
        every { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) } just runs

        mockkObject(SongUpdatePlaybackRefresh)
        coEvery { SongUpdatePlaybackRefresh.publish(any(), any(), any(), any()) } just runs

        mockkObject(Toaster)
        every { Toaster.done() } just runs
        every { Toaster.e(any<Int>(), any<Int>()) } just runs
        every { Toaster.e(any<String>(), any<Int>()) } just runs
        every { Toaster.w(any<String>(), any<Int>()) } just runs
        mockkObject(WaveformExtractor)
        every { WaveformExtractor.deleteWaveformOrThrow(any(), any()) } just runs
        mockkStatic("app.n_zik.android.GlobalVarsKt")
        every { appContext() } returns mockk<Context>(relaxed = true)

        every { binder.cache } returns cache
        every { binder.downloadCache } returns downloadCache

        // Deterministic regardless of the locale wiring done at app startup
        ArtistConjunctions.conjunctions = listOf("and")

        coEvery { songTable.findByIdDirect(any()) } returns null
        coEvery { artistTable.findByIdDirect(any()) } returns null
        coEvery { artistTable.findByNameDirect(any()) } returns null
    }

    @After
    fun tearDown() {
        ArtistConjunctions.conjunctions = conjunctionsBackup
        unmockkAll()
    }

    @Test
    fun playtimeOnlyUpdateSkipsTheFetch() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow

        runBlocking {
            runSongUpdate(binder, entry, SongUpdateSelection(playtime = true))
            coVerify(exactly = 0) { Innertube.song(any()) }
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        assertEquals(0L, updated.captured.totalPlayTimeMs)
        assertEquals("Stored title", updated.captured.title)
        // no authors box -> no reconcile
        coVerify(exactly = 0) { mapTable.deleteBySongId(any()) }
        verify(exactly = 1) { Toaster.done() }
    }

    @Test
    fun playtimeOnlyUpdateResetsNoFetchTtls() {
        // A playtime-only update has needsFetch == false, so no YTM fetch
        // happened and no metadata was refreshed: the 30-day fetch TTLs of

        // the artists, album and lyrics must NOT be invalidated (the
        // relaxed mocks would silently absorb a stray resetFetchTtl, so the

        // never-called assertions are what pin the guard).
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow

        runBlocking {
            runSongUpdate(binder, entry, SongUpdateSelection(playtime = true))
            coVerify(exactly = 0) { Innertube.song(any()) }
        }

        coVerify(exactly = 1) { songTable.updateReplace(any()) }
        coVerify(exactly = 0) { artistTable.resetFetchTtl(any()) }
        coVerify(exactly = 0) { albumTable.resetFetchTtl(any()) }
        coVerify(exactly = 0) { lyricsTable.resetFetchTtlBySongId(any()) }
        verify(exactly = 1) { Toaster.done() }
    }

    @Test
    fun aFetchBoxTriggersExactlyOneFetch() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem("Fetched title", listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A")))

        runBlocking {
            coEvery { Innertube.song(any()) } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(title = true))
            coVerify(exactly = 1) { Innertube.song("video_00001") }
        }
    }

    @Test
    fun titleBoxOnlyReplacesTheTitle() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem("Fetched title", listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A")))

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(title = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        assertEquals("Fetched title", updated.captured.title)
        // unticked boxes keep the stored values
        assertEquals("Stored artist", updated.captured.artistsText)
        assertEquals("https://stored/thumb", updated.captured.thumbnailUrl)
    }

    @Test
    fun authorsBoxReplacesArtistsTextAndReconcilesTheLinks() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem(
            "Fetched title",
            listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A"), SongUpdateProviderFixtures.author("siromaru", "UC_B"))
        )

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        // artistsText follows the fresh entry names (asSong join)
        assertEquals("Tanchiky, siromaru", updated.captured.artistsText)
        assertEquals("Stored title", updated.captured.title)

        // the complete list re-links inside the same transaction
        coVerify(exactly = 1) { mapTable.deleteBySongId("video_00001") }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_A")) }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_B")) }
        val artists = slot<List<Artist>>()
        coVerify(exactly = 1) { artistTable.upsert(capture(artists)) }
        assertEquals(setOf("Tanchiky", "siromaru"), artists.captured.map { it.name }.toSet())
        verify(exactly = 1) { Toaster.done() }
    }

    @Test
    fun thumbnailBoxAppliesTheFetchedThumbnail() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem("Fetched title", emptyList(), thumbnailUrl = "https://fetched/thumb")

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(thumbnail = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        assertEquals("https://fetched/thumb", updated.captured.thumbnailUrl)
        verify(exactly = 1) { SongUpdateCoverReset.reset(any(), "video_00001", "https://stored/thumb", "active", "https://fetched/thumb") }
        assertEquals("Stored title", updated.captured.title)
    }

    @Test
    fun existingChannelRowKeepsItsStoredNameInTheReconcile() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        coEvery { artistTable.findByIdDirect("UC_A") } returns Artist(id = "UC_A", name = "Stored Name A")
        coEvery { artistTable.findByIdDirect("UC_B") } returns null
        val item = SongUpdateProviderFixtures.songItem(
            "Fetched title",
            listOf(SongUpdateProviderFixtures.author("Entry A", "UC_A"), SongUpdateProviderFixtures.author("Entry B", "UC_B"))
        )

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val artists = slot<List<Artist>>()
        coVerify(exactly = 1) { artistTable.upsert(capture(artists)) }
        assertEquals(2, artists.captured.size)
        // the existing channel row keeps its stored name, the missing row
        // starts from the entry name
        assertEquals("Stored Name A", artists.captured.first { it.id == "UC_A" }.name)
        assertEquals("Entry B", artists.captured.first { it.id == "UC_B" }.name)
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_A")) }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_B")) }
    }

    @Test
    fun updateReplacePayloadTakesOutOfSnapshotFieldsFromTheStoredRow() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem("Fetched title", listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A")))

        // the entry carries model defaults (null/0/-1/false) - a snapshot built
        // from a MediaItem would clobber the stored row with those if the

        // re-read were missing
        assertEquals(null, entry.likedAt)
        assertEquals(0L, entry.totalPlayTimeMs)
        assertEquals(-1, entry.position)
        assertEquals(false, entry.isYoutubeSong)

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(title = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        assertEquals(123L, updated.captured.likedAt)
        assertEquals(4567L, updated.captured.totalPlayTimeMs)
        assertEquals(4, updated.captured.position)
        assertTrue(updated.captured.isYoutubeSong)
        // durationText is not a dialog field: the stored value survives
        assertEquals("3:00", updated.captured.durationText)
    }

    @Test
    fun `playback cache reset preserves offline bytes and shared format metadata`() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow

        runBlocking {
            runSongUpdate(binder, entry, SongUpdateSelection(cache = true))
        }

        verify(exactly = 1) { cache.removeResource("video_00001") }
        verify(exactly = 0) { downloadCache.removeResource(any()) }
        verify(exactly = 1) { WaveformExtractor.deleteWaveformOrThrow(any(), "video_00001") }
        coVerify(exactly = 0) { formatTable.deleteBySongId(any()) }
        coVerify(exactly = 0) { formatTable.updateContentLengthOf(any()) }
        coVerify(exactly = 0) { formatTable.upsert(any()) }
    }

    @Test
    fun cacheOpsAreSkippedWhenTheCacheBoxIsUnticked() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem("Fetched title", listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A")))

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(title = true))
        }

        verify(exactly = 0) { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { cache.removeResource(any()) }
        verify(exactly = 0) { downloadCache.removeResource(any()) }
        verify(exactly = 0) { WaveformExtractor.deleteWaveformOrThrow(any(), any()) }
        coVerify(exactly = 0) { formatTable.deleteBySongId(any()) }
        coVerify(exactly = 0) { formatTable.updateContentLengthOf(any()) }
    }

    @Test
    fun incompleteAuthorListUpdatesArtistsTextButLeavesLinksUntouched() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        coEvery { artistTable.findByNameDirect("LocalArtist") } returns
            Artist(id = "LOCAL_1", name = "LocalArtist")
        val item = SongUpdateProviderFixtures.songItem(
            "Fetched title",
            listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A"), SongUpdateProviderFixtures.author("LocalArtist", null))
        )

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        assertEquals("Tanchiky, LocalArtist", updated.captured.artistsText)
        // a names-only entry can't back the list: the mapping is never erased
        coVerify(exactly = 0) { mapTable.deleteBySongId(any()) }
        coVerify(exactly = 0) { mapTable.insertIgnore(any<SongArtistMap>()) }
    }

    @Test
    fun junkAuthorEntriesAreSkippedConsistentlyByTextAndLinks() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem(
            "Fetched title",
            listOf(
                SongUpdateProviderFixtures.author("&", "UC_SEP"),   // pure separator carrying a browse id
                SongUpdateProviderFixtures.author("and", "UC_AND"), // standalone conjunction with a browse id
                SongUpdateProviderFixtures.author("  ", null),      // blank name
                SongUpdateProviderFixtures.author("Tanchiky", "UC_A"),
                SongUpdateProviderFixtures.author("siromaru", "UC_B")
            )
        )

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        // The stored artistsText is written from the asSong copy of the entry
        // rules, the links from ArtistMappingReconcile.parseAuthorEntries:

        // both copies must skip the same junk entries, so the displayed text
        // and the re-linked artists describe the same artists.
        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        assertEquals("Tanchiky, siromaru", updated.captured.artistsText)

        val artists = slot<List<Artist>>()
        coVerify(exactly = 1) { artistTable.upsert(capture(artists)) }
        assertEquals(setOf("Tanchiky", "siromaru"), artists.captured.map { it.name }.toSet())
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_A")) }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_B")) }
        // the junk entries end up in neither copy
        coVerify(exactly = 0) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_SEP")) }
        coVerify(exactly = 0) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_AND")) }
    }

    @Test
    fun modifiedStoredArtistsTextIsResetAndReconciled() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow.copy(artistsText = "modified:Custom")
        val item = SongUpdateProviderFixtures.songItem("Fetched title", listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A")))

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        // Explicit update replaces the custom artist value.
        assertEquals("Tanchiky", updated.captured.artistsText)
        // The complete provider list also replaces its links.
        coVerify(exactly = 1) { mapTable.deleteBySongId("video_00001") }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_A")) }
    }

    @Test
    fun blankFetchedArtistsKeepTheStoredValue() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        // the video queue fetch returns an empty author list (the channel
        // byline is filtered out): fetched artistsText is ""
        val item = SongUpdateProviderFixtures.songItem("Fetched title", emptyList())

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        // the stored value survives the blank fetch
        assertEquals("Stored artist", updated.captured.artistsText)
        assertEquals("Stored title", updated.captured.title)
        // an empty list reconciles nothing
        coVerify(exactly = 0) { mapTable.deleteBySongId(any()) }
        coVerify(exactly = 0) { mapTable.insertIgnore(any<SongArtistMap>()) }
        coVerify(exactly = 0) { artistTable.upsert(any<List<Artist>>()) }
    }

    @Test
    fun nonBlankFetchedArtistsStillOverwriteTheStoredValue() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem("Fetched title", listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A")))

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        // the blank-fetch guard must not fire on a real fetch
        assertEquals("Tanchiky", updated.captured.artistsText)
        coVerify(exactly = 1) { mapTable.deleteBySongId("video_00001") }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_A")) }
    }

    @Test
    fun modifiedStoredArtistsTextSurvivesABlankFetch() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow.copy(artistsText = "modified:Custom")
        val item = SongUpdateProviderFixtures.songItem("Fetched title", emptyList())

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        // the custom value is authoritative even against a blank fetch
        assertEquals("modified:Custom", updated.captured.artistsText)
        coVerify(exactly = 0) { mapTable.deleteBySongId(any()) }
        coVerify(exactly = 0) { mapTable.insertIgnore(any<SongArtistMap>()) }
    }

    @Test
    fun updateResetsTheArtistAlbumAndLyricsFetchTtls() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        coEvery { mapTable.findArtistsOfDirect("video_00001") } returns
            listOf( Artist( id = "UC_A", name = "A" ), Artist( id = "UC_B", name = "B" ) )
        // A song can be mapped to several albums: every mapped album's TTL is
        // reset, not just one arbitrary row (findAlbumsOfDirect, no LIMIT 1).
        coEvery { albumMapTable.findAlbumsOfDirect("video_00001") } returns
            listOf( Album( id = "ALB_1" ), Album( id = "ALB_2" ) )
        val item = SongUpdateProviderFixtures.songItem( "Fetched title", emptyList() )

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult( Result.success( item ) )
            runSongUpdate( binder, entry, SongUpdateSelection( authors = true ) )
        }

        // the 30-day fetch TTLs are reset so the next playback re-fetches
        coVerify( exactly = 1 ) { artistTable.resetFetchTtl( "UC_A" ) }
        coVerify( exactly = 1 ) { artistTable.resetFetchTtl( "UC_B" ) }
        coVerify( exactly = 1 ) { albumTable.resetFetchTtl( "ALB_1" ) }
        coVerify( exactly = 1 ) { albumTable.resetFetchTtl( "ALB_2" ) }
        coVerify( exactly = 1 ) { lyricsTable.resetFetchTtlBySongId( "video_00001" ) }
    }

    @Test
    fun fetchFailureWritesNoFetchedField() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        // Mapped rows must exist for the TTL assertions below to be able to
        // fail: a failed fetch must not reset them (the gate is

        // `fetchedItem != null`, not "a fetch was requested").
        coEvery { mapTable.findArtistsOfDirect("video_00001") } returns listOf(Artist(id = "UC_A", name = "A"))
        coEvery { albumMapTable.findAlbumsOfDirect("video_00001") } returns listOf(Album(id = "ALB_1"))

        runBlocking {
            coEvery { Innertube.song("video_00001") } returns
                SongUpdateProviderFixtures.fetchResult(Result.failure<Innertube.SongItem?>(RuntimeException("network down")))
            runSongUpdate(binder, entry, SongUpdateSelection(title = true, authors = true, thumbnail = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        assertEquals("Stored title", updated.captured.title)
        assertEquals("Stored artist", updated.captured.artistsText)
        assertEquals("https://stored/thumb", updated.captured.thumbnailUrl)
        coVerify(exactly = 0) { mapTable.deleteBySongId(any()) }
        // nothing was re-fetched, so the cached pages are still as fresh as
        // before: no TTL invalidation on a failed fetch.
        coVerify(exactly = 0) { artistTable.resetFetchTtl(any()) }
        coVerify(exactly = 0) { albumTable.resetFetchTtl(any()) }
        coVerify(exactly = 0) { lyricsTable.resetFetchTtlBySongId(any()) }
        verify(exactly = 0) { Toaster.done() }
        verify(exactly = 1) { Toaster.e(any<String>(), android.widget.Toast.LENGTH_LONG) }
        coVerify(exactly = 0) { SongUpdatePlaybackRefresh.publish(any(), any(), any(), any()) }
    }

    @Test
    fun missingProviderCoverKeepsCustomCover() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow.copy(thumbnailUrl = "modified:file:///custom.jpg")
        // The suspend dialog action is awaited synchronously in this JVM test.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fetched", emptyList())))
            runSongUpdate(binder, entry, SongUpdateSelection(thumbnail = true))
        }
        val updated = slot<Song>()
        coVerify { songTable.updateReplace(capture(updated)) }
        assertEquals("modified:file:///custom.jpg", updated.captured.thumbnailUrl)
        verify(exactly = 0) { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) }
    }

    @Test
    fun lateDatabaseFailureDoesNotResetCoverOrInvalidateCaches() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        coEvery { lyricsTable.resetFetchTtlBySongId("video_00001") } throws IllegalStateException("late write failure")
        // The suspend dialog action is awaited synchronously in this JVM test.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", emptyList(), "https://provider/cover")))
            runSongUpdate(binder, entry, SongUpdateSelection(thumbnail = true, cache = true))
        }
        verify(exactly = 1) { internal.beginTransaction() }
        verify(exactly = 0) { internal.setTransactionSuccessful() }
        verify(exactly = 1) { internal.endTransaction() }
        verify(exactly = 0) { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { cache.removeResource(any()) }
        verify(exactly = 0) { downloadCache.removeResource(any()) }
        verify(exactly = 0) { WaveformExtractor.deleteWaveformOrThrow(any(), any()) }
    }

    @Test
    fun queuedUpdateDoesNothingAfterTheActiveProfileChanges() {
        val pending = CompletableDeferred<Unit>()
        val releaseWrite = CompletableDeferred<Unit>()
        coEvery { Database.awaitWriteBatch<Any?>(any(), any()) } coAnswers {
            pending.complete(Unit)
            releaseWrite.await()
            secondArg<suspend Database.() -> Any?>().invoke(Database)
        }
        // Hold the queued write until after switching the profile.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", emptyList(), "https://provider/cover")))
            val update = launch(start = CoroutineStart.UNDISPATCHED) {
                runSongUpdate(binder, entry, SongUpdateSelection(thumbnail = true))
            }
            withTimeout(5_000) { pending.await() }
            verify(exactly = 0) { Toaster.done() }
            every { getActiveProfile(any()) } returns "other-profile"
            releaseWrite.complete(Unit)
            update.join()
        }
        verify(exactly = 0) { internal.beginTransaction() }
        coVerify(exactly = 0) { songTable.updateReplace(any()) }
        verify(exactly = 0) { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) }
    }

    @Test
    fun pendingTransactionCannotReportSuccessOrRefreshPlayback() {
        val pending = CompletableDeferred<Unit>()
        val releaseWrite = CompletableDeferred<Unit>()
        coEvery { Database.awaitWriteBatch<Any?>(any(), any()) } coAnswers {
            pending.complete(Unit)
            releaseWrite.await()
            secondArg<suspend Database.() -> Any?>().invoke(Database)
        }
        coEvery { songTable.findByIdDirect(entry.id) } returns storedRow
        // Await the asynchronous dialog action while holding the queued write.
        runBlocking {
            coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", emptyList())))
            val update = launch(start = CoroutineStart.UNDISPATCHED) {
                runSongUpdate(binder, entry, SongUpdateSelection(title = true))
            }
            withTimeout(5_000) { pending.await() }
            assertTrue(update.isActive)
            verify(exactly = 0) { Toaster.done() }
            coVerify(exactly = 0) { SongUpdatePlaybackRefresh.publish(any(), any(), any(), any()) }
            releaseWrite.complete(Unit)
            update.join()
        }
        verify(exactly = 1) { internal.setTransactionSuccessful() }
        verify(exactly = 1) { internal.endTransaction() }
        coVerify(exactly = 1) { SongUpdatePlaybackRefresh.publish(binder, match { it.title == "Fresh" }, any(), "active") }
        verify(exactly = 1) { Toaster.done() }
    }

    @Test
    fun previouslyUnstoredMenuTargetIsInsertedBeforeBeingUpdated() {
        coEvery { songTable.findByIdDirect(entry.id) } returns null
        // The suspend dialog action must finish its transaction before assertions.
        runBlocking {
            coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", emptyList())))
            runSongUpdate(binder, entry, SongUpdateSelection(title = true))
        }
        coVerify(io.mockk.Ordering.ORDERED) {
            songTable.insertIgnore(entry)
            songTable.updateReplace(match { it.id == entry.id && it.title == "Fresh" })
        }
    }

    @Test
    fun invalidYoutubeIdentityPreservesCustomMetadataButStillAppliesLocalReset() {
        val invalid = storedRow.copy(id = "unmatched:import", title = "modified:Custom")
        coEvery { songTable.findByIdDirect(invalid.id) } returns invalid
        // Await the transaction before checking preservation and independent local work.
        runBlocking {
            runSongUpdate(binder, invalid, SongUpdateSelection(title = true, playtime = true))
        }
        coVerify(exactly = 0) { Innertube.song(any()) }
        coVerify { songTable.updateReplace(match { it.title == invalid.title && it.totalPlayTimeMs == 0L }) }
        verify(exactly = 0) { Toaster.done() }
        verify(exactly = 1) { Toaster.w(any<String>(), android.widget.Toast.LENGTH_LONG) }
    }

    @Test
    fun `different fetched video cannot replace metadata or remove custom cover`() {
        coEvery { songTable.findByIdDirect(entry.id) } returns storedRow
        val wrong = SongUpdateProviderFixtures.songItem("Wrong song", listOf(SongUpdateProviderFixtures.author("Wrong artist", "UC_WRONG")), "https://wrong/cover")
            .copy(info = Innertube.Info("Wrong song", NavigationEndpoint.Endpoint.Watch(videoId = "other_00001")))
        runBlocking {
            coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(wrong))
            runSongUpdate(binder, entry, SongUpdateSelection(true, true, true, true, true))
        }
        coVerify { songTable.updateReplace(match {
            it.title == storedRow.title && it.artistsText == storedRow.artistsText &&
                it.thumbnailUrl == storedRow.thumbnailUrl && it.totalPlayTimeMs == 0L
        }) }
        verify(exactly = 0) { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { artistTable.upsert(any<List<Artist>>()) }
        coVerify(exactly = 0) { SongUpdatePlaybackRefresh.publish(any(), any(), any(), any()) }
        verify { cache.removeResource(entry.id) }
    }

    @Test
    fun `artist reset removes linked custom row name and propagates agreeing copies`() {
        val artist = Artist("UC_A", "modified:Tangerl", bookmarkedAt = 123L)
        coEvery { songTable.findByIdDirect(entry.id) } returns storedRow.copy(artistsText = "modified:Tangerl")
        coEvery { artistTable.findByIdDirect(artist.id) } returns artist
        coEvery { mapTable.findArtistsOfDirect(entry.id) } returns listOf(artist)
        coEvery { mapTable.allSongsByDirect(artist.id) } returns listOf(
            storedRow.copy(id = "linked_0001", artistsText = "Tangerl"),
            storedRow.copy(id = "custom_0001", artistsText = "modified:Different"),
        )
        runBlocking {
            coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", listOf(SongUpdateProviderFixtures.author("Tanger", "UC_A")))))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }
        coVerify { artistTable.upsert(match<List<Artist>> { it.single() == artist.copy(name = "Tanger") }) }
        coVerify { songTable.updateArtists("linked_0001", "Tanger") }
        coVerify(exactly = 0) { songTable.updateArtists("custom_0001", any()) }
        coVerify { songTable.updateReplace(match { it.artistsText == "Tanger" }) }
    }

    @Test
    fun `artist reset preserves custom rows not previously linked to the target`() {
        val artist = Artist("UC_A", "modified:Other custom")
        coEvery { songTable.findByIdDirect(entry.id) } returns storedRow
        coEvery { artistTable.findByIdDirect(artist.id) } returns artist
        coEvery { mapTable.findArtistsOfDirect(entry.id) } returns emptyList()
        runBlocking {
            coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", listOf(SongUpdateProviderFixtures.author("Tanger", "UC_A")))))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }
        coVerify { artistTable.upsert(listOf(artist)) }
        coVerify(exactly = 0) { mapTable.allSongsByDirect(any()) }
    }

    @Test
    fun `provider 404 with local resets reports partial completion`() = runBlocking {
        val response = mockk<io.ktor.client.statement.HttpResponse>(relaxed = true)
        every { response.status } returns io.ktor.http.HttpStatusCode.NotFound
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.failure(
            io.ktor.client.plugins.ClientRequestException(response, "Not Found")))
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(title = true, playtime = true, favorite = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.METADATA_UNAVAILABLE), report.issues)
        coVerify { songTable.updateReplace(match { it.totalPlayTimeMs == 0L && it.likedAt == null }) }
    }

    @Test
    fun `fetch-only failure never claims other resets completed`() = runBlocking {
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.failure(IllegalStateException("Unavailable")))
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(title = true))
        assertEquals(false, report.completed)
        assertEquals(false, report.anyCompleted)
        assertEquals(setOf(SongUpdateIssue.METADATA_UNAVAILABLE), report.issues)
    }

    @Test
    fun `fetch IO failure is network but database IO failure is storage`() = runBlocking {
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.failure(java.net.UnknownHostException()))
        val network = runSongUpdateReport(binder, entry, SongUpdateSelection(title = true))
        assertEquals(setOf(SongUpdateIssue.NETWORK), network.issues)
        coEvery { songTable.updateReplace(any()) } throws java.io.IOException("Disk failure")
        val storage = runSongUpdateReport(binder, entry, SongUpdateSelection(playtime = true))
        assertEquals(setOf(SongUpdateIssue.STORAGE), storage.issues)
        assertEquals(false, storage.anyCompleted)
    }

    @Test
    fun `missing artists and cover are named while valid title completes`() = runBlocking {
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", emptyList())))
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(title = true, authors = true, thumbnail = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.MISSING_ARTISTS, SongUpdateIssue.MISSING_COVER), report.issues)
        verify(exactly = 0) { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `cache failure after committed reset is partial and never network`() = runBlocking {
        every { cache.removeResource(entry.id) } throws java.io.IOException("Disk failure")
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(playtime = true, cache = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.CACHE_CLEAR), report.issues)
        verify(exactly = 1) { internal.setTransactionSuccessful() }
    }

    @Test
    fun `cover failure after committed metadata is partial`() = runBlocking {
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", emptyList(), "https://provider/cover")))
        every { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) } throws java.io.IOException("Disk failure")
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(thumbnail = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.COVER_RESET), report.issues)
    }

    @Test
    fun `missing playback service and changed profile have distinct reasons`() = runBlocking {
        val cacheReport = runSongUpdateReport(null, entry, SongUpdateSelection(cache = true))
        assertEquals(setOf(SongUpdateIssue.CACHE_UNAVAILABLE), cacheReport.issues)
        every { getActiveProfile(any()) } returns "other"
        val profileReport = runSongUpdateReport(binder, entry, SongUpdateSelection(playtime = true), "active")
        assertEquals(setOf(SongUpdateIssue.PROFILE_CHANGED), profileReport.issues)
        assertEquals(false, profileReport.anyCompleted)
        coVerify(exactly = 0) { songTable.updateReplace(any()) }
    }

    @Test
    fun `cancellation inside provider Result propagates without resetting anything`() = runBlocking {
        val cancellation = kotlinx.coroutines.CancellationException("cancelled")
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.failure(cancellation))
        try {
            runSongUpdateReport(binder, entry, SongUpdateSelection(title = true, playtime = true))
            org.junit.Assert.fail("Cancellation must propagate")
        } catch (actual: kotlinx.coroutines.CancellationException) {
            org.junit.Assert.assertSame(cancellation, actual)
        }
        coVerify(exactly = 0) { songTable.updateReplace(any()) }
    }

    @Test
    fun `incomplete artist links report partial while preserving mapping safeguards`() = runBlocking {
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(
            SongUpdateProviderFixtures.songItem("Fresh", listOf(SongUpdateProviderFixtures.author("Named artist")))))
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(authors = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.INCOMPLETE_ARTISTS), report.issues)
        coVerify(exactly = 0) { mapTable.deleteBySongId(any()) }
    }

    @Test
    fun `wrong video reports ignored information without touching custom cover`() = runBlocking {
        val wrong = SongUpdateProviderFixtures.songItem("Wrong", emptyList(), "https://wrong/cover").copy(
            info = Innertube.Info("Wrong", NavigationEndpoint.Endpoint.Watch(videoId = "other_00001")))
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(wrong))
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(thumbnail = true))
        assertEquals(setOf(SongUpdateIssue.WRONG_SONG), report.issues)
        assertEquals(false, report.anyCompleted)
        verify(exactly = 0) { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `explicit provider without a title preserves stored title and reports missing title`() = runBlocking {
        coEvery { songTable.findByIdDirect(entry.id) } returns storedRow
        for (title in listOf<String?>(null, "", "   ")) {
            val provider = SongUpdateProviderFixtures.songItem("Temporary", emptyList()).let {
                it.copy(info = requireNotNull(it.info).copy(name = title), explicit = true)
            }
            coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(provider))
            val failed = runSongUpdateReport(binder, entry, SongUpdateSelection(title = true))
            assertEquals(setOf(SongUpdateIssue.MISSING_TITLE), failed.issues)
            assertEquals(false, failed.anyCompleted)
            val partial = runSongUpdateReport(binder, entry, SongUpdateSelection(title = true, playtime = true))
            assertTrue(partial.partial)
            assertEquals(setOf(SongUpdateIssue.MISSING_TITLE), partial.issues)
        }
        coVerify(exactly = 6) { songTable.updateReplace(match { it.title == storedRow.title }) }
        coVerify(exactly = 0) { SongUpdatePlaybackRefresh.publish(any(), any(), any(), any()) }
    }

    @Test
    fun `author fallback issue reaches partial report while selected local reset completes`() = runBlocking {
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", emptyList())))
        coEvery { withVideoAuthorFallback(any(), any(), any(), any(), any()) } coAnswers {
            arg<(SongUpdateIssue) -> Unit>(3)(SongUpdateIssue.NETWORK)
            secondArg<Innertube.SongItem?>()
        }
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(authors = true, playtime = true))
        assertTrue(report.partial)
        assertTrue(SongUpdateIssue.NETWORK in report.issues)
        coVerify { songTable.updateReplace(match { it.totalPlayTimeMs == 0L }) }
    }

    @Test
    fun `waveform deletion failure reports partial after playback cache removal completes`() = runBlocking {
        every { WaveformExtractor.deleteWaveformOrThrow(any(), entry.id) } throws java.io.IOException("Waveform file locked")
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(cache = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.CACHE_CLEAR), report.issues)
        verify(exactly = 1) { cache.removeResource(entry.id) }
        verify(exactly = 1) { WaveformExtractor.deleteWaveformOrThrow(any(), entry.id) }
        coVerify(exactly = 0) { Innertube.song(any()) }
    }

}
