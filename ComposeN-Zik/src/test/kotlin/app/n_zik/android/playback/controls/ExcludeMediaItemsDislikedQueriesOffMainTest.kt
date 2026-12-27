package app.n_zik.android.playback.controls

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaMetadata
import app.n_zik.android.R
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.database.Database
import app.n_zik.android.playback.utils.DISLIKE_CANDIDATE_LIMIT
import app.n_zik.android.data.database.tables.SongTable
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #606 (part 2, lot C) -- `Player.excludeMediaItems`
 * uses up to three candidate or library reads inside `runBlocking(NzikDispatchers.DATA)`.
 * Database work runs on the named dispatcher instead of
 * the caller's thread, while the public API stays synchronous (the caller waits for the
 * filtered list).
 *
 * JUnit 4 + [RobolectricTestRunner] (executed through the project's junit-vintage-engine on the
 * JUnit 5 platform, the Robolectric runner only works with JUnit 4) because
 * `context.preferences` needs a real SharedPreferences. The caller is a named single-thread
 * executor standing in for the main thread (same technique as ForcePlayAtIndexDispatchTest).
 *
 * [Config] pins the SDK explicitly: with Android resources on the unit-test classpath,
 * tests running on the default (target) SDK would trigger Android's
 * `ApplicationSharedMemory` bootstrap, whose raw FileDescriptor reflection does not work
 * on the JVM (same as every other Robolectric test in this module).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ExcludeMediaItemsDislikedQueriesOffMainTest {

    private fun mediaItem(id: String) = MediaItem.Builder().setMediaId(id).build()

    private fun setDislikeModes(context: Context, mode: DislikeMode) {
        context.preferences.edit().run {
            putString(excludeDislikedSongsKey, mode.name)
            putString(excludeDislikedArtistsKey, mode.name)
            putString(excludeDislikedAlbumsKey, mode.name)
            apply()
        }
    }

    @Test
    fun `adding one track and adding a group agree on the duration limit`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setDislikeModes(context, DislikeMode.Disabled)
        mockkObject(Toaster)
        every { Toaster.n(R.string.player_excluded_song_count_format, formatArgs = anyVararg()) } returns Unit
        val player = mockk<Player>()
        val tracks = listOf("03:00", "10:00", "15:00", null).mapIndexed { index, duration ->
            mediaItem(index.toString()).buildUpon().setMediaMetadata(MediaMetadata.Builder()
                .setExtras(Bundle().apply { putString("durationText", duration) }).build()).build()
        }
        for (limit in listOf(DurationInMinutes.`10`, DurationInMinutes.Disabled)) {
            context.preferences.edit().putString(excludeSongsWithDurationLimitKey, limit.name).apply()
            val expected = if (limit == DurationInMinutes.Disabled) tracks else listOf(tracks.first(), tracks.last())
            assertEquals(expected, player.excludeMediaItems(tracks, context))
            assertEquals(expected, tracks.filterNot { player.excludeMediaItem(it, context) })
        }
    }

    @Test
    fun `play next reports and skips a single track that reaches the duration limit`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setDislikeModes(context, DislikeMode.Disabled)
        context.preferences.edit().putString(excludeSongsWithDurationLimitKey, DurationInMinutes.`10`.name).apply()
        mockkObject(Toaster)
        every { Toaster.n(R.string.player_excluded_song_count_format, formatArgs = arrayOf(1)) } returns Unit
        val player = mockk<Player>()
        val longTrack = mediaItem("long-track").buildUpon()
            .setMediaMetadata(MediaMetadata.Builder()
                .setExtras(Bundle().apply { putString("durationText", "10:00") })
                .build())
            .build()

        assertFalse(player.addNextOffMain(listOf(longTrack), context))

        verify(exactly = 1) { Toaster.n(R.string.player_excluded_song_count_format, formatArgs = arrayOf(1)) }
        verify { player wasNot Called }
    }

    @After
    fun teardown() {
        unmockkAll()
    }

    @Test
    fun `excludeMediaItems runs the three disliked queries off the caller thread`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setDislikeModes(context, DislikeMode.Enabled)

        val songTable = mockk<SongTable>()
        var songsThread: String? = null
        var artistsThread: String? = null
        var albumsThread: String? = null
        coEvery { songTable.dislikedSongIdsAmong(listOf("a", "b")) } answers {
            songsThread = Thread.currentThread().name
            emptyList<String>()
        }
        coEvery { songTable.songIdsByDislikedArtistsAmong(listOf("a", "b")) } answers {
            artistsThread = Thread.currentThread().name
            emptyList<String>()
        }
        coEvery { songTable.songIdsByDislikedAlbumsAmong(listOf("a", "b")) } answers {
            albumsThread = Thread.currentThread().name
            emptyList<String>()
        }
        mockkObject(Database)
        every { Database.songTable } returns songTable

        val player = mockk<Player>(relaxed = true)
        val items = listOf(mediaItem("a"), mediaItem("b"))

        val caller: ExecutorService = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "fake-main") }
        try {
            val result = caller.submit(Callable { player.excludeMediaItems(items, context) }).get()

            assertNotNull("dislikedSongIdsAmong was never executed", songsThread)
            assertNotNull("songIdsByDislikedArtistsAmong was never executed", artistsThread)
            assertNotNull("songIdsByDislikedAlbumsAmong was never executed", albumsThread)
            assertNotEquals(
                "disliked-songs query must not run on the caller's (UI-simulating) thread",
                "fake-main",
                songsThread
            )
            assertNotEquals(
                "disliked-artists query must not run on the caller's (UI-simulating) thread",
                "fake-main",
                artistsThread
            )
            assertNotEquals(
                "disliked-albums query must not run on the caller's (UI-simulating) thread",
                "fake-main",
                albumsThread
            )

            // Empty query results -> the list is unchanged; each query ran exactly once.
            assertEquals(items, result)
            coVerify(exactly = 1) {
                songTable.dislikedSongIdsAmong(listOf("a", "b"))
                songTable.songIdsByDislikedArtistsAmong(listOf("a", "b"))
                songTable.songIdsByDislikedAlbumsAmong(listOf("a", "b"))
            }
        } finally {
            caller.shutdownNow()
        }
    }

    @Test
    fun `excludeMediaItems issues no disliked queries when the settings are disabled`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setDislikeModes(context, DislikeMode.Disabled)

        val songTable = mockk<SongTable>()
        mockkObject(Database)
        every { Database.songTable } returns songTable

        val player = mockk<Player>(relaxed = true)
        val items = listOf(mediaItem("a"))

        assertEquals(items, player.excludeMediaItems(items, context))

        coVerify(exactly = 0) {
            songTable.dislikedSongIdsAmong(any())
            songTable.songIdsByDislikedArtistsAmong(any())
            songTable.songIdsByDislikedAlbumsAmong(any())
            songTable.getAllDislikedIds()
            songTable.getSongsByDislikedArtists()
            songTable.getSongsByDislikedAlbums()
        }
    }

    @Test
    fun largeSelectionsKeepOneGlobalReadPerCategoryAndEmptyOnesSkipRoom() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setDislikeModes(context, DislikeMode.Enabled)
        val table = mockk<SongTable>()
        mockkObject(Database)
        every { Database.songTable } returns table
        coEvery { table.getAllDislikedIds() } returns listOf("0")
        coEvery { table.getSongsByDislikedArtists() } returns listOf("1")
        coEvery { table.getSongsByDislikedAlbums() } returns listOf("2")
        val player = mockk<Player>(relaxed = true)
        val input = List(DISLIKE_CANDIDATE_LIMIT + 1) { mediaItem(it.toString()) }
        assertEquals(emptyList<MediaItem>(), player.excludeMediaItems(emptyList(), context))
        assertEquals(input.drop(3), player.excludeMediaItems(input, context))
        coVerify(exactly = 1) {
            table.getAllDislikedIds()
            table.getSongsByDislikedArtists()
            table.getSongsByDislikedAlbums()
        }
        coVerify(exactly = 0) {
            table.dislikedSongIdsAmong(any())
            table.songIdsByDislikedArtistsAmong(any())
            table.songIdsByDislikedAlbumsAmong(any())
        }
    }

    @Test
    fun overlappingExclusionsPreserveOrderAndRepeatedTracks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setDislikeModes(context, DislikeMode.Enabled)
        val table = mockk<SongTable>()
        mockkObject(Database)
        every { Database.songTable } returns table
        val ids = listOf("d", "a", "b", "c", "e")
        coEvery { table.dislikedSongIdsAmong(ids) } returns listOf("a")
        coEvery { table.songIdsByDislikedArtistsAmong(ids) } returns listOf("a", "b")
        coEvery { table.songIdsByDislikedAlbumsAmong(ids) } returns listOf("c")
        val player = mockk<Player>(relaxed = true)
        val input = listOf("d", "a", "b", "c", "e", "d").map(::mediaItem)
        assertEquals(listOf("d", "e", "d"), player.excludeMediaItems(input, context).map { it.mediaId })
        coEvery { table.songIdsByDislikedAlbumsAmong(ids) } throws IllegalStateException("album read failed")
        assertEquals(listOf("d", "c", "e", "d"), player.excludeMediaItems(input, context).map { it.mediaId })
    }
}
