package app.n_zik.android.playback.services.automotive.session.selection

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.session.MediaSession
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals

import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.components.ui.screens.home.ondevice.getProfileLocalSongs
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.core.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.core.ondevice.scanDeviceLibrary
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.preferences.DislikeMode
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Format
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.session.selection.AutoSelectionTestFixtures.fakeDownload
import app.n_zik.android.playback.services.automotive.session.selection.AutoSelectionTestFixtures.onDatabase
import app.n_zik.android.playback.services.automotive.session.selection.AutoSelectionTestFixtures.seedDislikedAlbumFixture
import app.n_zik.android.playback.services.automotive.session.selection.AutoSelectionTestFixtures.upsertSong
import app.n_zik.android.playback.services.automotive.session.selection.AutoSelectionTestFixtures.upsertSongWithLikedAt
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants.ID_LUCKY_SHUFFLE
import app.n_zik.android.core.recommendations.QuickPicksRepository
import app.n_zik.android.core.settings.excludeDislikedAlbumsKey
import app.n_zik.android.core.settings.excludeDislikedSongsKey
import app.n_zik.android.core.settings.preferences

internal class AutoSelectionExclusionScenarios(
    private val context: Context,
    private val callback: AutoSessionCallback,
) {
    /** Drives the public selection entry point and returns the resolved queue. */
    fun setMediaItems(mediaId: String, startIndex: Int = 0): MediaSession.MediaItemsWithStartPosition {
        // The session is never touched by the resolution path, a mock is enough.
        val session = mockk<MediaSession>()
        val future = callback.onSetMediaItems(
            session,
            mockk<MediaSession.ControllerInfo>(),
            mutableListOf(MediaItem.Builder().setMediaId(mediaId).build()),
            startIndex,
            0L
        )
        // ListenableFuture.get() is a blocking API, runBlocking is forced here
        // (AGENTS.md runBlocking exception).
        return runBlocking { future.get() }
    }

    fun dislikedShuffle() {
        // Finish the suspend Room writes before selecting the disliked shuffle action.
        runBlocking {
            upsertSongWithLikedAt("dis-1", -1L)
            upsertSongWithLikedAt("dis-2", -1L)
            upsertSong("plain-1")
        }
        val result = setMediaItems(AutoSessionConstants.ID_SONGS_DISLIKED_SHUFFLE)
        assertEquals(setOf("dis-1", "dis-2"), result.mediaItems.map { it.mediaId }.toSet())
        // The _PLAY_ALL variant resolves the same list (the Disliked category is
        // never filtered, in either mode).
        val playAll = setMediaItems(AutoSessionConstants.ID_SONGS_DISLIKED_SHUFFLE.replace("_SHUFFLE", "_PLAY_ALL"))
        assertEquals(setOf("dis-1", "dis-2"), playAll.mediaItems.map { it.mediaId }.toSet())
    }

    fun dislikedSelectedOccurrence() {
        // Finish the suspend Room writes before selecting the specific track occurrence.
        runBlocking {
            upsertSongWithLikedAt("dis-1", -1L)
            upsertSongWithLikedAt("dis-2", -1L)
            upsertSong("plain-1")
        }
        val result = setMediaItems("SONGS_DISLIKED/dis-2")
        assertEquals(setOf("dis-1", "dis-2"), result.mediaItems.map { it.mediaId }.toSet())
        assertEquals("dis-2", result.mediaItems[result.startIndex].mediaId)
    }

    fun allShuffleExcludesDisliked() {
        // Finish the suspend Room writes before opening the all-songs shuffle.
        runBlocking {
            upsertSong("ok-1")
            upsertSong("ok-2")
            upsertSongWithLikedAt("dis-1", -1L)
        }
        val result = setMediaItems(AutoSessionConstants.ID_SONGS_ALL_SHUFFLE)
        assertEquals(setOf("ok-1", "ok-2"), result.mediaItems.map { it.mediaId }.toSet())
    }

    fun allShuffleWithDislikesDisabled() {
        // Finish the suspend Room writes before selecting with dislike exclusion disabled.
        runBlocking {
            upsertSong("ok-1")
            upsertSongWithLikedAt("dis-1", -1L)
        }
        // Phone settings: "exclude disliked" off -> the queue mirrors the unfiltered list.
        context.preferences.edit().putString(excludeDislikedSongsKey, DislikeMode.Disabled.name).apply()
        try {
            val result = setMediaItems(AutoSessionConstants.ID_SONGS_ALL_SHUFFLE)
            assertEquals(setOf("ok-1", "dis-1"), result.mediaItems.map { it.mediaId }.toSet())
        } finally {
            context.preferences.edit().remove(excludeDislikedSongsKey).apply()
        }
    }

    fun allSelection() {
        // Finish the suspend Room writes before checking the all-songs selection.
        runBlocking {
            upsertSong("ok-1")
            upsertSong("ok-2")
            upsertSongWithLikedAt("dis-1", -1L)
            upsertSongWithLikedAt("dis-2", -1L)
        }
        // The queue mirrors the filtered browse list: disliked songs stay out
        // (same excludedIds the browse SONGS_ALL branch applies).
        val result = setMediaItems("SONGS_ALL/ok-1")
        assertEquals(setOf("ok-1", "ok-2"), result.mediaItems.map { it.mediaId }.toSet())
        assertEquals("ok-1", result.mediaItems[result.startIndex].mediaId)
    }

    // ---------- Downloaded / OnDevice / Cached: disliked exclusion in the queues ----------

    fun currentDownloadEligibility() {
        // Finish the suspend Room writes before checking current download eligibility.
        runBlocking {
            upsertSongWithLikedAt("dl-ok", null)
            upsertSongWithLikedAt("dl-dis", -1L)
            upsertSongWithLikedAt("dl-pending", null)
        }
        val downloads = mockk<MyDownloadHelper>(relaxed = true)
        every { downloads.boundDownloadCache() } returns null
        every { downloads.downloads } returns MutableStateFlow(
            mapOf(
                "dl-ok" to fakeDownload("dl-ok", Download.STATE_COMPLETED),
                "dl-dis" to fakeDownload("dl-dis", Download.STATE_COMPLETED),
                "dl-pending" to fakeDownload("dl-pending", Download.STATE_QUEUED),
            )
        )
        val selection = AutoSelectionExclusionScenarios(context, AutoSessionCallback(context, Database, downloads))
        val result = selection.setMediaItems(AutoSessionConstants.ID_SONGS_DOWNLOADED_SHUFFLE)
        assertEquals(setOf("dl-ok"), result.mediaItems.map { it.mediaId }.toSet())

        context.preferences.edit().putString(excludeDislikedSongsKey, DislikeMode.Disabled.name).apply()
        try {
            val disabled = selection.setMediaItems(AutoSessionConstants.ID_SONGS_DOWNLOADED_SHUFFLE)
            assertEquals(setOf("dl-ok", "dl-dis"), disabled.mediaItems.map { it.mediaId }.toSet())
        } finally {
            context.preferences.edit().remove(excludeDislikedSongsKey).apply()
        }
    }

    // The synchronous scenario waits for suspend Room and session work before checking device eligibility.
    fun currentDeviceEligibility() = runBlocking<Unit> {
        val songOk = Song(id = "local:5", title = "Local OK", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000)
        val songDis = Song(id = "local:6", title = "Local DIS", durationText = null, thumbnailUrl = null, likedAt = -1L, totalPlayTimeMs = 1000)
        onDatabase {
            Database.songTable.upsert(songOk)
            Database.songTable.upsert(songDis)
        }
        val deviceLibrary = "app.n_zik.android.core.ondevice.DeviceLibraryKt"
        val localSongs = "app.n_zik.android.components.ui.screens.home.ondevice.ProfileLocalSongsKt"
        mockkStatic(deviceLibrary, localSongs)
        try {
            every { any<Context>().isDeviceLibraryEnabled(any()) } returns true
            coEvery { any<Context>().scanDeviceLibrary(false) } returns DeviceLibrarySnapshot(songIds = setOf(songOk.id, songDis.id))
            every { any<Context>().getProfileLocalSongs(any(), any(), any()) } returns flowOf(
                mapOf(songOk to "/storage/emulated/0/Music/ok.mp3", songDis to "/storage/emulated/0/Music/dis.mp3")
            )
            val result = setMediaItems(AutoSessionConstants.ID_SONGS_ONDEVICE_SHUFFLE)
            assertEquals(setOf("local:5"), result.mediaItems.map { it.mediaId }.toSet())

            context.preferences.edit().putString(excludeDislikedSongsKey, DislikeMode.Disabled.name).apply()
            try {
                val disabled = setMediaItems(AutoSessionConstants.ID_SONGS_ONDEVICE_SHUFFLE)
                assertEquals(setOf("local:5", "local:6"), disabled.mediaItems.map { it.mediaId }.toSet())
            } finally {
                context.preferences.edit().remove(excludeDislikedSongsKey).apply()
            }
        } finally {
            unmockkStatic(deviceLibrary, localSongs)
        }
    }

    // This synchronous fixture waits for the car session's selection against real cache files.
    @UnstableApi
    fun cachedRanges() = runBlocking<Unit> {
        onDatabase {
            upsertSong("cache-ok")
            upsertSongWithLikedAt("cache-dis", -1L)
            upsertSong("partial")
            Database.formatTable.upsert(Format(songId = "cache-dis", contentLength = 456L))
        }
        val entries = mapOf("cache-ok" to AutoCachedBytes(), "cache-dis" to AutoCachedBytes(), "partial" to AutoCachedBytes(bytes = 2))
        withPhysicalAutoCache(context, entries) { cache ->
            callback.binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
            every { callback.binder.cache } returns cache
            val result = setMediaItems(AutoSessionConstants.ID_SONGS_CACHED_SHUFFLE)
            assertEquals(setOf("cache-ok"), result.mediaItems.map { it.mediaId }.toSet())
            val legacyAction = AutoMediaIdContract.playlistShuffle(AutoSessionConstants.ID_CACHED)
            val legacy = setMediaItems(legacyAction)
            assertEquals(listOf("cache-ok"), legacy.mediaItems.map { it.mediaId })

            context.preferences.edit().putString(excludeDislikedSongsKey, DislikeMode.Disabled.name).apply()
            try {
                val home = setMediaItems(AutoSessionConstants.ID_SONGS_CACHED_SHUFFLE)
                assertEquals(listOf("cache-ok"), home.mediaItems.map { it.mediaId })
                val legacyWithDisliked = setMediaItems(legacyAction)
                assertEquals(setOf("cache-ok", "cache-dis"), legacyWithDisliked.mediaItems.map { it.mediaId }.toSet())
            } finally {
                context.preferences.edit().remove(excludeDislikedSongsKey).apply()
            }
        }
    }

    fun luckyFallback() {
        // Finish the suspend Room writes before checking the lucky-shuffle fallback.
        runBlocking {
            upsertSong("lib-1")
            upsertSongWithLikedAt("dis-1", -1L)
        }
        mockkObject(QuickPicksRepository)
        try {
            every { QuickPicksRepository.currentSongs(any()) } returns emptyList()
            val result = setMediaItems(ID_LUCKY_SHUFFLE)
            assertEquals(setOf("lib-1"), result.mediaItems.map { it.mediaId }.toSet())
        } finally {
            unmockkObject(QuickPicksRepository)
        }
    }

    // ---------- Albums / Artists: triple dislike exclusion in the queues ----------

    fun albumCollectionExcludesDislikes() {
        // Finish the suspend Room seed before shuffling the album collection.
        runBlocking { seedDislikedAlbumFixture() }
        val result = setMediaItems(AutoSessionConstants.ID_ALBUMS_LIBRARY_SHUFFLE)
        assertEquals(setOf("alb-ok-1"), result.mediaItems.map { it.mediaId }.toSet())
    }

    fun albumCollectionWithDislikesDisabled() {
        // Finish the suspend Room seed before shuffling with dislike exclusion disabled.
        runBlocking { seedDislikedAlbumFixture() }
        context.preferences.edit().putString(excludeDislikedAlbumsKey, DislikeMode.Disabled.name).apply()
        try {
            val result = setMediaItems(AutoSessionConstants.ID_ALBUMS_LIBRARY_SHUFFLE)
            assertEquals(setOf("alb-ok-1", "alb-dis-1"), result.mediaItems.map { it.mediaId }.toSet())
        } finally {
            context.preferences.edit().remove(excludeDislikedAlbumsKey).apply()
        }
    }

    // The synchronous scenario waits for suspend Room work before checking artist-detail selection.
    fun artistDetailExemption() = runBlocking<Unit> {
        // Finish seeding both artists in Room before opening either detail.
        runBlocking {
            onDatabase {
                upsertSong("art-ok-1")
                upsertSong("art-dis-1")
                Database.artistTable.insertIgnore(Artist(id = "UCok"))
                Database.artistTable.insertIgnore(Artist(id = "UCdis", dislikedAt = 1L))
                Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "art-ok-1", artistId = "UCok"))
                // art-dis-1 belongs to the normal artist AND the disliked one -
                // the phone's artist queue is NOT triple-filtered (user decision:

                // details follow the app), so it stays in the queue.
                Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "art-dis-1", artistId = "UCok"))
                Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "art-dis-1", artistId = "UCdis"))
            }
        }
        val result = setMediaItems("artist/UCok/art-ok-1")
        assertEquals(setOf("art-ok-1", "art-dis-1"), result.mediaItems.map { it.mediaId }.toSet())
        assertEquals("art-ok-1", result.mediaItems[result.startIndex].mediaId)
    }

    // The synchronous scenario waits for suspend Room work before checking the three filters together.
    fun tripleFilteredAllSelection() = runBlocking<Unit> {
        // Finish staging the suspend Room writes before requesting the filtered selection.
        runBlocking {
            onDatabase {
                upsertSong("ok-1")
                upsertSong("via-art")
                upsertSong("via-alb")
                Database.artistTable.insertIgnore(Artist(id = "UCdis", dislikedAt = 1L))
                Database.albumTable.insertIgnore(Album(id = "ALB-DIS", dislikedAt = 1L))
                Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "via-art", artistId = "UCdis"))
                Database.songAlbumMapTable.map("via-alb", "ALB-DIS", 0)
            }
        }
        val result = setMediaItems("SONGS_ALL/ok-1")
        assertEquals(setOf("ok-1"), result.mediaItems.map { it.mediaId }.toSet())
    }
}
