package app.n_zik.android.feature.player.components.lyrics.fetching

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout

import androidx.media3.common.C
import app.n_zik.android.betterlyrics.BetterLyrics
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.kugou.KuGou
import app.n_zik.lrclib.LrcLib

internal class LyricsFetchWorkerAutoScenarios(
    private val fixture: LyricsWorkerTestFixture,
) {

    fun `Auto prioritizes KuGou synced over LRCLIB plain text`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = {
            Result.success(LrcLib.LyricsVariants(LrcLib.Lyrics(" "), LrcLib.Lyrics("Untimed lyrics")))
        }
        val timedLyrics = "[00:01.00]Hello"
        fixture.kuGouLyricsResult = Result.success(KuGou.Lyrics(timedLyrics))

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, setOf(LyricsProvider.LrcLib, LyricsProvider.KuGou))

        coVerify(exactly = 0) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(listOf(LyricsProvider.LrcLib, LyricsProvider.KuGou), fixture.providerCalls)
        assertEquals(1, fixture.lrcLibSearchCalls)
        assertEquals(1, fixture.kuGouLyricsCalls)
        assertEquals(timedLyrics, fixture.upserts.single().data)
    }

    fun `Auto reuses the successful LRCLIB response for plain text after KuGou misses`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = {
            Result.success(LrcLib.LyricsVariants(null, LrcLib.Lyrics("Untimed lyrics")))
        }

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, setOf(LyricsProvider.LrcLib, LyricsProvider.KuGou))

        assertEquals(listOf(LyricsProvider.LrcLib, LyricsProvider.KuGou), fixture.providerCalls)
        assertEquals(1, fixture.lrcLibSearchCalls)
        assertEquals(LyricsType.Unsynced.name, fixture.upserts.single().type)
        assertEquals("Untimed lyrics", fixture.upserts.single().data)
    }

    fun `Auto retries a failed LRCLIB search after KuGou misses`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = {
            if (fixture.lrcLibSearchCalls == 1) Result.failure(Exception("LRCLIB unavailable"))
            else Result.success(LrcLib.LyricsVariants(null, LrcLib.Lyrics("Untimed lyrics")))
        }

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, setOf(LyricsProvider.LrcLib, LyricsProvider.KuGou))

        assertEquals(listOf(LyricsProvider.LrcLib, LyricsProvider.KuGou, LyricsProvider.LrcLib), fixture.providerCalls)
        assertEquals(LyricsType.Unsynced.name, fixture.upserts.single().type)
        assertEquals("Untimed lyrics", fixture.upserts.single().data)
    }

    fun `Auto reaches YouTube after both LRCLIB searches time out`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = {
            withTimeout(1) {
                delay(2)
                Result.success(LrcLib.LyricsVariants(null, null))
            }
        }
        fixture.innertubeLyricsResult = Result.success("YouTube lyrics")

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, setOf(LyricsProvider.LrcLib, LyricsProvider.KuGou, LyricsProvider.YouTube))

        assertEquals(listOf(LyricsProvider.LrcLib, LyricsProvider.KuGou, LyricsProvider.LrcLib), fixture.providerCalls)
        assertEquals(1, fixture.innertubeLyricsCalls)
        assertEquals("YouTube lyrics", fixture.upserts.single().data)
    }

    fun `Auto continues from null synced responses to the enabled plain text source`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.kuGouLyricsResult = null
        fixture.innertubeLyricsResult = Result.success("A line without timings")

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, setOf(LyricsProvider.KuGou, LyricsProvider.YouTube))

        assertEquals(0, fixture.lrcLibSearchCalls)
        assertEquals(1, fixture.kuGouLyricsCalls)
        assertEquals(1, fixture.innertubeLyricsCalls)
        assertEquals(LyricsType.Unsynced.name, fixture.upserts.single().type)
    }

    fun `Auto can reach YouTube without a track duration`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.innertubeLyricsResult = Result.success("A line without timings")

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, setOf(LyricsProvider.KuGou, LyricsProvider.YouTube)) {
            C.TIME_UNSET
        }

        assertEquals(0, fixture.kuGouLyricsCalls)
        assertEquals(1, fixture.innertubeLyricsCalls)
        assertEquals(LyricsType.Unsynced.name, fixture.upserts.single().type)
    }

    fun `provider cancellation stops Auto before the next source`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = { Result.failure(CancellationException("cancelled")) }

        val fetchJob = launch {
            fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, setOf(LyricsProvider.LrcLib, LyricsProvider.KuGou))
        }
        fetchJob.join()

        assertTrue(fetchJob.isCancelled)
        assertEquals(1, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
        assertTrue(fixture.upserts.isEmpty())
    }

    fun `Auto stores a line-only BetterLyrics result as Synced`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        coEvery { BetterLyrics.fetchTTML(any(), any(), any(), any()) } returns """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body><div><p begin="00:00:01.000">A timed line</p></div></body>
            </tt>
        """.trimIndent()

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, setOf(LyricsProvider.BetterLyrics))

        assertEquals(LyricsType.Synced.name, fixture.upserts.single().type)
        assertEquals(null, globalLastUnSyncedAttemptMediaId)
    }

    fun `Auto preserves a manual Sync edit when BetterLyrics only finds line timings`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val edit = Lyrics("song1", LyricsType.Synced.name, "[00:01.00]My lyrics", isEdited = true)
        val oldAuto = Lyrics("song1", LyricsType.Karaoke.name, "[00:01.00]Old automatic result")
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(oldAuto, edit))
        coEvery { BetterLyrics.fetchTTML(any(), any(), any(), any()) } returns """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body><div><p begin="00:00:01.000">Provider result</p></div></body>
            </tt>
        """.trimIndent()

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, setOf(LyricsProvider.BetterLyrics))

        assertEquals(edit, fixture.lyricsUpdates.single())
        assertTrue(fixture.upserts.isEmpty())
    }

    fun `reopening a completed empty search reports that no lyrics are available`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val providers = setOf(LyricsProvider.YouTube)

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Unsynced, providers)
        fixture.errorUpdates.clear()
        fixture.checkedLrc.clear()
        fixture.checkedKugou.clear()
        fixture.checkedInnertube.clear()
        fixture.fetch(fixture.worker(testScheduler), LyricsType.Unsynced, providers)

        assertEquals(1, fixture.innertubeLyricsCalls)
        assertEquals(listOf(true), fixture.errorUpdates)
        assertEquals(listOf(true), fixture.checkedLrc)
        assertEquals(listOf(true), fixture.checkedKugou)
        assertEquals(listOf(true), fixture.checkedInnertube)
    }

    fun `manually retrying Auto can replace a fresh result and stops at first success`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val fresh = Lyrics("song1", LyricsType.Unsynced.name, "Fresh", lastFetchedAt = System.currentTimeMillis())
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(fresh))
        val syncedLyrics = "[00:01.00]New lyrics"
        fixture.lrcLibResponse = { Result.success(LrcLib.LyricsVariants(LrcLib.Lyrics(syncedLyrics), null)) }

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, setOf(LyricsProvider.LrcLib, LyricsProvider.KuGou), forceAutoRetry = true)

        assertEquals(fresh, fixture.lyricsUpdates.single())
        assertEquals(syncedLyrics, fixture.upserts.single().data)
        assertEquals(1, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
    }

    fun `reopening Auto after all enabled sources miss does not try them again`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val providers = setOf(LyricsProvider.KuGou, LyricsProvider.YouTube)

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, providers)
        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, providers)

        assertEquals(1, fixture.kuGouLyricsCalls)
        assertEquals(1, fixture.innertubeLyricsCalls)
        assertEquals(listOf(true, true), fixture.errorUpdates)
    }
}
