package app.n_zik.android.feature.library.songs.dialog.update

import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

import androidx.media3.datasource.cache.Cache
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail

import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.tables.SongArtistMapTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.integration.audiobar.waveform.WaveformExtractor
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.playback.song

internal class SongUpdateOutcomeScenarios(
    private val songTable: SongTable,
    private val mapTable: SongArtistMapTable,
    private val database: DatabaseInitializer,
    private val cache: Cache,
    private val binder: PlayerServiceModern.Binder,
    private val entry: Song,
    private val storedRow: Song,
) {

    fun `provider 404 with local resets reports partial completion`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        val response = mockk<HttpResponse>(relaxed = true)
        every { response.status } returns HttpStatusCode.NotFound
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.failure(
            ClientRequestException(response, "Not Found")))
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(title = true, playtime = true, favorite = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.METADATA_UNAVAILABLE), report.issues)
        coVerify { songTable.updateReplace(match { it.totalPlayTimeMs == 0L && it.likedAt == null }) }
    }

    fun `fetch-only failure never claims other resets completed`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.failure(IllegalStateException("Unavailable")))
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(title = true))
        assertEquals(false, report.completed)
        assertEquals(false, report.anyCompleted)
        assertEquals(setOf(SongUpdateIssue.METADATA_UNAVAILABLE), report.issues)
    }

    fun `fetch IO failure is network but database IO failure is storage`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.failure(UnknownHostException()))
        val network = runSongUpdateReport(binder, entry, SongUpdateSelection(title = true))
        assertEquals(setOf(SongUpdateIssue.NETWORK), network.issues)
        coEvery { songTable.updateReplace(any()) } throws IOException("Disk failure")
        val storage = runSongUpdateReport(binder, entry, SongUpdateSelection(playtime = true))
        assertEquals(setOf(SongUpdateIssue.STORAGE), storage.issues)
        assertEquals(false, storage.anyCompleted)
    }

    fun `missing artists and cover are named while valid title completes`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", emptyList())))
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(title = true, authors = true, thumbnail = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.MISSING_ARTISTS, SongUpdateIssue.MISSING_COVER), report.issues)
        verify(exactly = 0) { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) }
    }

    fun `cache failure after committed reset is partial and never network`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        every { cache.removeResource(entry.id) } throws IOException("Disk failure")
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(playtime = true, cache = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.CACHE_CLEAR), report.issues)
        verify(exactly = 1) { database.setTransactionSuccessful() }
    }

    fun `cover failure after committed metadata is partial`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", emptyList(), "https://provider/cover")))
        every { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) } throws IOException("Disk failure")
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(thumbnail = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.COVER_RESET), report.issues)
    }

    fun `missing playback service and changed profile have distinct reasons`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        val cacheReport = runSongUpdateReport(null, entry, SongUpdateSelection(cache = true))
        assertEquals(setOf(SongUpdateIssue.CACHE_UNAVAILABLE), cacheReport.issues)
        every { getActiveProfile(any()) } returns "other"
        val profileReport = runSongUpdateReport(binder, entry, SongUpdateSelection(playtime = true), "active")
        assertEquals(setOf(SongUpdateIssue.PROFILE_CHANGED), profileReport.issues)
        assertEquals(false, profileReport.anyCompleted)
        coVerify(exactly = 0) { songTable.updateReplace(any()) }
    }

    fun `cancellation inside provider Result propagates without resetting anything`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        val cancellation = CancellationException("cancelled")
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.failure(cancellation))
        try {
            runSongUpdateReport(binder, entry, SongUpdateSelection(title = true, playtime = true))
            fail("Cancellation must propagate")
        } catch (actual: CancellationException) {
            assertSame(cancellation, actual)
        }
        coVerify(exactly = 0) { songTable.updateReplace(any()) }
    }

    fun `incomplete artist links report partial while preserving mapping safeguards`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(
            SongUpdateProviderFixtures.songItem("Fresh", listOf(SongUpdateProviderFixtures.author("Named artist")))))
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(authors = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.INCOMPLETE_ARTISTS), report.issues)
        coVerify(exactly = 0) { mapTable.deleteBySongId(any()) }
    }

    fun `wrong video reports ignored information without touching custom cover`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        val wrong = SongUpdateProviderFixtures.songItem("Wrong", emptyList(), "https://wrong/cover").copy(
            info = Innertube.Info("Wrong", NavigationEndpoint.Endpoint.Watch(videoId = "other_00001")))
        coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(wrong))
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(thumbnail = true))
        assertEquals(setOf(SongUpdateIssue.WRONG_SONG), report.issues)
        assertEquals(false, report.anyCompleted)
        verify(exactly = 0) { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) }
    }

    fun `explicit provider without a title preserves stored title and reports missing title`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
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

    fun `author fallback issue reaches partial report while selected local reset completes`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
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

    fun `waveform deletion failure reports partial after playback cache removal completes`() = runBlocking {
        // Wait for suspend updates and their mocked writes before JUnit returns.
        every { WaveformExtractor.deleteWaveformOrThrow(any(), entry.id) } throws IOException("Waveform file locked")
        val report = runSongUpdateReport(binder, entry, SongUpdateSelection(cache = true))
        assertTrue(report.partial)
        assertEquals(setOf(SongUpdateIssue.CACHE_CLEAR), report.issues)
        verify(exactly = 1) { cache.removeResource(entry.id) }
        verify(exactly = 1) { WaveformExtractor.deleteWaveformOrThrow(any(), entry.id) }
        coVerify(exactly = 0) { Innertube.song(any()) }
    }
}
