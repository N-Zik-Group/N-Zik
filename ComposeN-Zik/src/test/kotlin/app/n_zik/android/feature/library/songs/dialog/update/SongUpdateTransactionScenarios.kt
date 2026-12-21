package app.n_zik.android.feature.library.songs.dialog.update

import androidx.media3.datasource.cache.Cache
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.tables.LyricsTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.integration.audiobar.waveform.WaveformExtractor
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.song

internal class SongUpdateTransactionScenarios(
    private val songTable: SongTable,
    private val lyricsTable: LyricsTable,
    private val internal: DatabaseInitializer,
    private val cache: Cache,
    private val downloadCache: Cache,
    private val binder: PlayerServiceModern.Binder,
    private val entry: Song,
    private val storedRow: Song,
) {
    fun usesStoredRowForUnselectedFields() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem("Fetched title", listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A")))

        // the entry carries model defaults (null/0/-1/false) - a snapshot built
        // from a MediaItem would clobber the stored row with those if the

        // re-read were missing
        assertEquals(null, entry.likedAt)
        assertEquals(0L, entry.totalPlayTimeMs)
        assertEquals(-1, entry.position)
        assertEquals(false, entry.isYoutubeSong)

        // Wait for the write batch before capturing the merged row.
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

    fun rollsBackBeforeSideEffects() {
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

    fun skipsQueuedWriteAfterProfileChange() {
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

    fun publishesOnlyAfterCommit() {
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

    fun insertsMissingSongBeforeUpdate() {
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
}
