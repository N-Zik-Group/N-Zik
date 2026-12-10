package app.n_zik.android.playback.services.automotive.session

import app.n_zik.android.core.network.utils.NetworkQualityHelper
import android.app.Application
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.repository.QuickPicksRepository
import app.n_zik.android.enums.DislikeMode
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.playback.services.automotive.models.AutoSearchState
import app.n_zik.android.playback.services.automotive.session.AutoSessionConstants.ID_LUCKY_SHUFFLE
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.playback.services.automotive.session.AutoSelectionTestFixtures.onDatabase
import app.n_zik.android.playback.services.automotive.session.AutoSelectionTestFixtures.seedRewindPlaylists
import app.n_zik.android.playback.services.automotive.session.AutoSelectionTestFixtures.upsertSong

/**
 * Test-only application: MainApplication.onCreate() migrates credentials via
 * AndroidKeyStore (MasterKey), which is not available on the Robolectric JVM.
 * MainApplication is final, so Dependencies.application is a mock wired to
 * this app's context — enough for the Room DB under test (same pattern as
 * `MediaItemUtilsTest`).
 */
class TestApplication : Application()

/**
 * Issue #777 — consumer-side pin of [AutoSessionCallback.onSetMediaItems]: the
 * selection mediaIds emitted by the browse detail handlers must resolve to a
 * NON-empty queue built from the right song list, with the right start index.
 *
 * The parser alone is pinned by `AutoMediaIdContractTest`; this class proves the
 * resolver actually consumes those ids — a regression that makes
 * `parseSongSelection` return null for well-formed ids, drops the
 * `playlistSongsById` lookup, or inverts the lucky-shuffle fallback would
 * leave `AutoMediaIdContractTest` green while breaking playback on the head unit.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class AutoSessionCallbackSelectionTest {

    private val scenarios
        get() = AutoSelectionExclusionScenarios(context, callback)

    private lateinit var context: Context
    private lateinit var callback: AutoSessionCallback

    @Before
    fun setUp() {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        val app = ApplicationProvider.getApplicationContext<TestApplication>()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)
        context = app
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
        // The real singleton object: the `downloaded shuffle` test sets its
        // `downloads` property directly (set + restore, no `mockkObject`) —

        // the object's inline instrumentation can be left stale by other
        // classes in the same JVM, and a direct set/restore is immune.
        callback = AutoSessionCallback(context, Database, MyDownloadHelper)
        AutoSearchState.clear()
    }

    @After
    fun tearDown() {
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
        AutoSearchState.clear()
    }

    private fun setMediaItems(mediaId: String, startIndex: Int = 0): MediaSession.MediaItemsWithStartPosition =
        scenarios.setMediaItems(mediaId, startIndex)

    @Test
    fun `local numeric playlist shuffle resolves its own songs`() = runBlocking<Unit> {
        runBlocking {
            onDatabase {
                Database.playlistTable.insertIgnore(Playlist(id = 123, name = "PL 123"))
                upsertSong("p123-1")
                upsertSong("p123-2")
                Database.songPlaylistMapTable.map("p123-1", 123)
                Database.songPlaylistMapTable.map("p123-2", 123)
            }
        }
        val result = setMediaItems("PLAYLIST_SHUFFLE/123")
        assertEquals(setOf("p123-1", "p123-2"), result.mediaItems.map { it.mediaId }.toSet())
    }

    @Test
    fun `library all shuffle mirrors the phone all tab queue`() = runBlocking<Unit> {
        // The phone's All-tab queue (HomeLibrary.getSelectedSongs) flattens EVERY
        // displayed playlist — YT, pinned and rewind included — then Shuffler.play

        // applies the triple dislike exclusion. The automotive queue must match:
        // before the fix it silently dropped the YT and pinned playlists.
        runBlocking {
            onDatabase {
                Database.playlistTable.insertIgnore(Playlist(id = 1, name = "YT One", browseId = "VL1", isYoutubePlaylist = true))
                Database.playlistTable.insertIgnore(Playlist(id = 2, name = "pinned:Two"))
                Database.playlistTable.insertIgnore(Playlist(id = 3, name = "rewind-monthly:202601"))
                Database.playlistTable.insertIgnore(Playlist(id = 4, name = "Plain"))
                upsertSong("liball-yt")
                upsertSong("liball-pinned")
                upsertSong("liball-rewind")
                upsertSong("liball-plain")
                Database.songPlaylistMapTable.map("liball-yt", 1)
                Database.songPlaylistMapTable.map("liball-pinned", 2)
                Database.songPlaylistMapTable.map("liball-rewind", 3)
                Database.songPlaylistMapTable.map("liball-plain", 4)
            }
        }
        val result = setMediaItems(AutoSessionConstants.ID_PLAYLISTS_LOCAL_SHUFFLE)
        assertEquals(4, result.mediaItems.size)
        assertEquals(setOf("liball-yt", "liball-pinned", "liball-rewind", "liball-plain"), result.mediaItems.map { it.mediaId }.toSet())
    }

    @Test
    fun `online playlist shuffle resolves the songs scoped to that playlist`() {
        AutoSearchState.playlistSongsById =
            mapOf("OLAKabc" to listOf(Song.makePlaceholder("ol-1"), Song.makePlaceholder("ol-2")))
        val result = setMediaItems("PLAYLIST_SHUFFLE/OLAKabc")
        assertEquals(setOf("ol-1", "ol-2"), result.mediaItems.map { it.mediaId }.toSet())
    }

    @Test
    fun `favorites pseudo-playlist shuffle resolves the local favorites`() {
        // Pre-fix this id resolved through the in-memory map (never populated for
        // pseudo ids) and produced an empty queue — "Unable to perform the selection".
        runBlocking {
            onDatabase {
                upsertSong("fav-1", liked = true)
                upsertSong("fav-2", liked = true)
                upsertSong("not-fav")
            }
        }
        val result = setMediaItems("PLAYLIST_SHUFFLE/FAVORITES")
        assertEquals(setOf("fav-1", "fav-2"), result.mediaItems.map { it.mediaId }.toSet())
    }

    @Test
    fun `artist detail selection resolves the artist queue with the right start index`() = runBlocking<Unit> {
        runBlocking {
            onDatabase {
                upsertSong("art-1")
                upsertSong("art-2")
                Database.artistTable.insertIgnore(Artist(id = "UCartist"))
                Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "art-1", artistId = "UCartist"))
                Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "art-2", artistId = "UCartist"))
            }
        }
        val result = setMediaItems("artist/UCartist/art-2")
        assertEquals(setOf("art-1", "art-2"), result.mediaItems.map { it.mediaId }.toSet())
        assertEquals("art-2", result.mediaItems[result.startIndex].mediaId)
    }

    @Test
    fun `album detail selection resolves the album queue with the right start index`() = runBlocking<Unit> {
        runBlocking {
            onDatabase {
                upsertSong("alb-1")
                upsertSong("alb-2")
                Database.albumTable.insertIgnore(Album(id = "LOCAL_ALBUM_9"))
                Database.songAlbumMapTable.map("alb-1", "LOCAL_ALBUM_9", 0)
                Database.songAlbumMapTable.map("alb-2", "LOCAL_ALBUM_9", 1)
            }
        }
        val result = setMediaItems("album/LOCAL_ALBUM_9/alb-1")
        assertEquals(setOf("alb-1", "alb-2"), result.mediaItems.map { it.mediaId }.toSet())
        assertEquals("alb-1", result.mediaItems[result.startIndex].mediaId)
    }

    @Test
    fun `lucky shuffle falls back to the local library when quick picks are empty`() {
        runBlocking {
            onDatabase {
                upsertSong("lib-1")
                upsertSong("lib-2")
            }
        }
        mockkObject(QuickPicksRepository)
        try {
            every { QuickPicksRepository.trendingList } returns MutableStateFlow<List<Song>>(emptyList())
            every { QuickPicksRepository.relatedPage } returns MutableStateFlow(null)
            val result = setMediaItems(ID_LUCKY_SHUFFLE)
            assertEquals(setOf("lib-1", "lib-2"), result.mediaItems.map { it.mediaId }.toSet())
        } finally {
            unmockkObject(QuickPicksRepository)
        }
    }

    @Test
    fun `malformed detail selection resolves to an empty queue without throwing`() {
        // The legacy two-segment "artist/{songId}" shape: the resolver must fail
        // gracefully (empty queue + warning log), not throw out of onSetMediaItems.
        val result = setMediaItems("artist/broken")
        assertTrue(result.mediaItems.isEmpty())
    }

    // ---------- Rewind sub-group shuffles + selection ----------

    @Test
    fun `rewind month shuffle resolves only the monthly playlist songs`() {
        runBlocking { seedRewindPlaylists() }
        val result = setMediaItems(AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH_SHUFFLE)
        assertEquals(setOf("rw-m-1", "rw-m-2"), result.mediaItems.map { it.mediaId }.toSet())
        // The _PLAY_ALL variant resolves the same list.
        val playAll = setMediaItems(AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH_SHUFFLE.replace("_SHUFFLE", "_PLAY_ALL"))
        assertEquals(setOf("rw-m-1", "rw-m-2"), playAll.mediaItems.map { it.mediaId }.toSet())
    }

    @Test
    fun `rewind year shuffle resolves only the yearly playlist songs`() {
        runBlocking { seedRewindPlaylists() }
        val result = setMediaItems(AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR_SHUFFLE)
        assertEquals(setOf("rw-y-1"), result.mediaItems.map { it.mediaId }.toSet())
        // The _PLAY_ALL variant resolves the same list.
        val playAll = setMediaItems(AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR_SHUFFLE.replace("_SHUFFLE", "_PLAY_ALL"))
        assertEquals(setOf("rw-y-1"), playAll.mediaItems.map { it.mediaId }.toSet())
    }

    @Test
    fun `rewind all shuffle resolves the deduplicated union of monthly yearly and alltime`() {
        runBlocking { seedRewindPlaylists() }
        val result = setMediaItems(AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL_SHUFFLE)
        assertEquals(setOf("rw-m-1", "rw-m-2", "rw-y-1", "rw-a-1"), result.mediaItems.map { it.mediaId }.toSet())
        // The _PLAY_ALL variant resolves the same union.
        val playAll = setMediaItems(AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL_SHUFFLE.replace("_SHUFFLE", "_PLAY_ALL"))
        assertEquals(setOf("rw-m-1", "rw-m-2", "rw-y-1", "rw-a-1"), playAll.mediaItems.map { it.mediaId }.toSet())
    }

    @Test
    fun `rewind playlist song selection resolves the playlist queue with the right start index`() {
        runBlocking { seedRewindPlaylists() }
        val result = setMediaItems("playlist/101/rw-m-2")
        assertEquals(setOf("rw-m-1", "rw-m-2"), result.mediaItems.map { it.mediaId }.toSet())
        assertEquals("rw-m-2", result.mediaItems[result.startIndex].mediaId)
    }

    // ---------- Disliked category ----------

    @Test
    fun `disliked shuffle resolves only the disliked songs`() = scenarios.dislikedShuffle()

    @Test
    fun `disliked selection resolves the disliked queue with the right start index`() = scenarios.dislikedSelectedOccurrence()

    @Test
    fun `songs all shuffle never queues a disliked song`() = scenarios.allShuffleExcludesDisliked()

    @Test
    fun `songs all shuffle queues the disliked songs when phone DislikeMode is disabled`() = scenarios.allShuffleWithDislikesDisabled()

    @Test
    fun `songs all selection builds its queue from the filtered list`() = scenarios.allSelection()


    @Test
    fun `downloaded shuffle never queues a disliked song`() = scenarios.currentDownloadEligibility()

    @Test
    fun `on-device shuffle never queues a disliked song`() = scenarios.currentDeviceEligibility()

    @UnstableApi
    @Test
    fun `cached shuffle queues complete ranges without a format and respects disliked exclusion`() = scenarios.cachedRanges()

    @Test
    fun `lucky shuffle fallback never queues a disliked song`() = scenarios.luckyFallback()


    @Test
    fun `albums library shuffle excludes songs of disliked albums`() = scenarios.albumCollectionExcludesDislikes()

    @Test
    fun `albums library shuffle keeps the songs of disliked albums when the albums DislikeMode is off`() =
        scenarios.albumCollectionWithDislikesDisabled()

    @Test
    fun `artist selection queue keeps every track (no triple filter, phone parity)`() = scenarios.artistDetailExemption()

    @Test
    fun `songs all selection queue excludes songs of disliked artists and albums`() = scenarios.tripleFilteredAllSelection()
}
