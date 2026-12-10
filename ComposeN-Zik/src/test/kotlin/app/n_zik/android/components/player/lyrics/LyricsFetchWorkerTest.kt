package app.n_zik.android.components.player.lyrics

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

import androidx.media3.common.C
import com.metrolist.music.betterlyrics.BetterLyrics
import com.metrolist.music.betterlyrics.TTMLParser
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.kugou.KuGou
import app.n_zik.lrclib.LrcLib

class LyricsFetchWorkerTest {

    private val fixture = LyricsWorkerTestFixture()
    private val lyricsFetchWorkerAutoScenarios = LyricsFetchWorkerAutoScenarios(fixture)

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `unsynced path saves LrcLib unsynced lyrics and skips other sources`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = { Result.success(LrcLib.LyricsVariants(null, LrcLib.Lyrics("plain lyrics text"))) }

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Unsynced)

        assertEquals(1, fixture.upserts.size)
        assertEquals(LyricsType.Unsynced.name, fixture.upserts.first().type)
        assertEquals("plain lyrics text", fixture.upserts.first().data)
        assertEquals(1, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
        assertEquals(0, fixture.innertubeLyricsCalls)
        coVerify(exactly = 0) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(listOf(true, false), fixture.fetchingStates)
        assertEquals(null, fixture.lyricsUpdates.last())
    }

    @Test
    fun `second fetch for same song is deduplicated without network`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Karaoke)
        fixture.fetch(fixture.worker(testScheduler), LyricsType.Karaoke)

        coVerify(exactly = 1) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(0, fixture.upserts.size)
        assertEquals("song1", globalLastKaraokeAttemptMediaId)
    }

    @Test
    fun `cancellation during duration wait aborts chain without network calls`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()

        val fetchJob = launch {
            fixture.fetch(fixture.worker(testScheduler), LyricsType.Karaoke, durationProvider = { C.TIME_UNSET })
        }
        delay(300)
        fetchJob.cancelAndJoin()

        assertTrue(fetchJob.isCancelled)
        coVerify(exactly = 0) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(0, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
        assertEquals(0, fixture.upserts.size)
        assertEquals(null, globalLastKaraokeAttemptMediaId)

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Karaoke)

        coVerify(exactly = 1) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
    }

    @Test
    fun `karaoke path parses TTML on media dispatcher and saves karaoke lyrics`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()

        val mediaExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "media-test") }
        val fetchThreads = CopyOnWriteArrayList<String>()
        val parseThreads = CopyOnWriteArrayList<String>()
        val lrcThreads = CopyOnWriteArrayList<String>()
        val parsedLines = listOf(
            TTMLParser.ParsedLine(
                text = "Hello world",
                startTime = 1.0,
                words = listOf(
                    TTMLParser.ParsedWord("Hello", 1.0, 1.5),
                    TTMLParser.ParsedWord("world", 1.5, 2.0)
                )
            )
        )

        mockkObject(TTMLParser)
        every { TTMLParser.parseTTML(any()) } answers {
            parseThreads += Thread.currentThread().name
            parsedLines
        }
        every { TTMLParser.toLRC(any()) } answers {
            lrcThreads += Thread.currentThread().name
            "[00:01.00]Hello world\n<Hello:1.0:1.5|world:1.5:2.0>\n"
        }
        coEvery { BetterLyrics.fetchTTML(any(), any(), any(), any()) } answers {
            fetchThreads += Thread.currentThread().name
            "<tt></tt>"
        }

        fixture.fetch(fixture.worker(testScheduler, mediaDispatcher = mediaExecutor.asCoroutineDispatcher()), LyricsType.Karaoke)

        assertEquals(1, fixture.upserts.size)
        assertEquals(LyricsType.Karaoke.name, fixture.upserts.first().type)
        assertTrue(fixture.upserts.first().data.orEmpty().contains("[00:01.00]Hello world"))

        assertEquals(listOf("media-test"), parseThreads)
        assertEquals(listOf("media-test"), lrcThreads)
        assertEquals(1, fetchThreads.size)
        assertTrue(fetchThreads[0] != "media-test", "fetchTTML must not run on the media dispatcher")

        unmockkAll()
        mediaExecutor.shutdown()
    }

    @Test
    fun `synced path saves BetterLyrics synced lyrics with real TTML parser`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()

        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="00:00:01.000">Hello world</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        coEvery { BetterLyrics.fetchTTML(any(), any(), any(), any()) } returns ttml

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Synced)

        assertEquals(1, fixture.upserts.size)
        assertEquals(LyricsType.Synced.name, fixture.upserts.first().type)
        assertTrue(fixture.upserts.first().data.orEmpty().contains("[00:01.00]Hello world"))
        assertEquals(0, fixture.lrcLibSearchCalls)
    }

    @Test
    fun `unsynced fallback uses YouTube when LrcLib fails`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = { Result.failure(Exception("lrc down")) }
        fixture.innertubeLyricsResult = Result.success("youtube lyrics")

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Unsynced)

        assertEquals(1, fixture.upserts.size)
        assertEquals(LyricsType.Unsynced.name, fixture.upserts.first().type)
        assertEquals("youtube lyrics", fixture.upserts.first().data)
        assertTrue(fixture.checkedInnertube.contains(true))
    }

    @Test
    fun `synced fallback chain falls through to KuGou`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val kugouText = "[00:01.00]Hello\n[00:02.00]World"
        fixture.lrcLibResponse = { Result.failure(Exception("lrc down")) }
        fixture.kuGouLyricsResult = Result.success(KuGou.Lyrics(kugouText))

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Synced)

        assertEquals(1, fixture.upserts.size)
        assertEquals(LyricsType.Synced.name, fixture.upserts.first().type)
        assertEquals(kugouText, fixture.upserts.first().data)
        assertEquals(0, fixture.innertubeLyricsCalls)
    }

    @Test
    fun `edited lyrics already stored trigger no network call and no write in their own mode`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val edited = Lyrics("song1", LyricsType.Unsynced.name, "my own text", isEdited = true)
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(edited))

        // Only the Unsynced check is active in this mode, and the edited row's own check is off.
        fixture.fetch(fixture.worker(testScheduler), LyricsType.Unsynced)

        assertEquals(0, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
        assertEquals(0, fixture.innertubeLyricsCalls)
        coVerify(exactly = 0) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(0, fixture.upserts.size)
        assertEquals(edited, fixture.lyricsUpdates.last())
    }

    @Test
    fun `edited row with expired TTL triggers no fetch and no write`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val edited = Lyrics(
            songId = "song1",
            type = LyricsType.Karaoke.name,
            data = "[00:01.00]Hello\n<Hello:1.0:1.5|world:1.5:2.0>",
            isEdited = true,
            lastFetchedAt = System.currentTimeMillis() - 31L * 24 * 60 * 60 * 1000
        )
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(edited))

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Karaoke)

        coVerify(exactly = 0) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(0, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.upserts.size)
        assertEquals(edited, fixture.lyricsUpdates.last())
    }

    @Test
    fun `fetch stamps lastFetchedAt on the written row`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = { Result.success(LrcLib.LyricsVariants(null, LrcLib.Lyrics("plain lyrics text"))) }

        val before = System.currentTimeMillis()
        fixture.fetch(fixture.worker(testScheduler), LyricsType.Unsynced)
        val after = System.currentTimeMillis()

        assertEquals(1, fixture.upserts.size)
        val stamp = checkNotNull(fixture.upserts.first().lastFetchedAt) { "expected lastFetchedAt to be stamped on the written row" }
        assertTrue(stamp >= before && stamp <= after)
    }

    @Test
    fun `expired word-timed row is re-fetched and overwritten with a fresh stamp`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val expired = Lyrics(
            songId = "song1",
            type = LyricsType.Karaoke.name,
            data = "[00:00.00]Old\n<Old:0.0:1.0>",
            lastFetchedAt = System.currentTimeMillis() - 31L * 24 * 60 * 60 * 1000
        )
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(expired))

        val parsedLines = listOf(
            TTMLParser.ParsedLine(
                text = "Hello world",
                startTime = 1.0,
                words = listOf(
                    TTMLParser.ParsedWord("Hello", 1.0, 1.5),
                    TTMLParser.ParsedWord("world", 1.5, 2.0)
                )
            )
        )
        mockkObject(TTMLParser)
        every { TTMLParser.parseTTML(any()) } returns parsedLines
        every { TTMLParser.toLRC(any()) } returns "[00:01.00]Hello world\n<Hello:1.0:1.5|world:1.5:2.0>\n"
        coEvery { BetterLyrics.fetchTTML(any(), any(), any(), any()) } returns "<tt></tt>"

        val before = System.currentTimeMillis()
        fixture.fetch(fixture.worker(testScheduler), LyricsType.Karaoke)
        val after = System.currentTimeMillis()

        assertEquals(1, fixture.upserts.size)
        assertEquals(LyricsType.Karaoke.name, fixture.upserts.first().type)
        assertTrue(fixture.upserts.first().data.orEmpty().contains("Hello world"))
        val stamp = checkNotNull(fixture.upserts.first().lastFetchedAt) { "expected lastFetchedAt to be stamped on the overwritten row" }
        assertTrue(stamp >= before && stamp <= after)
    }

    @Test
    fun `expired word-timed cache is retained when its provider fails`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val expired = Lyrics(
            songId = "song1",
            type = LyricsType.Karaoke.name,
            data = "[00:00.00]Old\n<Old:0.0:1.0>",
            lastFetchedAt = System.currentTimeMillis() - 31L * 24 * 60 * 60 * 1000,
        )
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(expired))

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto)
        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto)

        assertEquals(listOf(expired, expired), fixture.lyricsUpdates)
        assertTrue(fixture.upserts.isEmpty())
        coVerify(exactly = 1) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(0, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
        assertEquals(0, fixture.innertubeLyricsCalls)
    }

    @Test
    fun `opening Auto with fresh Karaoke does not fill absent sibling rows`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val fresh = Lyrics(
            songId = "song1",
            type = LyricsType.Karaoke.name,
            data = "[00:00.00]Fresh\n<Fresh:0.0:1.0>",
            lastFetchedAt = System.currentTimeMillis(),
        )
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(fresh))

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto)

        assertEquals(fresh, fixture.lyricsUpdates.single())
        coVerify(exactly = 0) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(0, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
        assertEquals(0, fixture.innertubeLyricsCalls)
        assertTrue(fixture.upserts.isEmpty())
    }

    @Test
    fun `reopening Auto checks karaoke once and keeps cached line timings`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val fresh = Lyrics("song1", LyricsType.Synced.name, "[00:00.00]Fresh", lastFetchedAt = System.currentTimeMillis())
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(fresh))

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto)
        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto)

        assertEquals(listOf(fresh, fresh), fixture.lyricsUpdates)
        assertEquals(listOf(true, false, false), fixture.fetchingStates)
        coVerify(exactly = 1) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(0, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
        assertEquals(0, fixture.innertubeLyricsCalls)
        assertTrue(fixture.upserts.isEmpty())
    }

    @Test
    fun `Auto upgrades cached plain lyrics using only enabled timed providers`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val plain = Lyrics("song1", LyricsType.Unsynced.name, "Plain", lastFetchedAt = System.currentTimeMillis())
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(plain))
        fixture.lrcLibResponse = { Result.success(LrcLib.LyricsVariants(LrcLib.Lyrics("[00:01.00]Line"), null)) }

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Auto, enabledProviders = setOf(LyricsProvider.LrcLib))

        assertEquals(plain, fixture.lyricsUpdates.first())
        assertEquals(LyricsType.Synced.name, fixture.upserts.single().type)
        coVerify(exactly = 0) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(listOf(LyricsProvider.LrcLib), fixture.providerCalls)
        assertEquals(0, fixture.innertubeLyricsCalls)
    }

    @Test
    fun `empty LrcLib result does not wipe an existing non-empty unsynced row`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val stored = Lyrics("song1", LyricsType.Unsynced.name, "my stored lyrics") // unstamped, not edited
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(stored))
        every { fixture.lyricsDao.findBySongIdAndType("song1", LyricsType.Unsynced.name) } returns flowOf(stored)

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Unsynced)

        assertTrue(fixture.upserts.isEmpty()) // the empty result must not clear the stored row
        assertEquals(1, fixture.lrcLibSearchCalls)
    }

    @Test
    fun `empty LrcLib synced result does not wipe an existing non-empty synced row`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val stored = Lyrics("song1", LyricsType.Synced.name, "synced lines") // unstamped, not edited
        every { fixture.lyricsDao.findAllBySongId(any()) } returns flowOf(listOf(stored))
        every { fixture.lyricsDao.findBySongIdAndType("song1", LyricsType.Synced.name) } returns flowOf(stored)
        // BetterLyrics (default null) and LrcLib synced (default null) both come back empty.

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Synced)

        assertTrue(fixture.upserts.isEmpty()) // the empty result must not clear the stored row
    }

    @Test
    fun `fetched lyrics do not overwrite an edit saved while the fetch was in flight`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = { Result.success(LrcLib.LyricsVariants(null, LrcLib.Lyrics("fetched text"))) }
        // The emission the fetch decided on held no lyrics; the edit lands before the write.
        every { fixture.lyricsDao.findBySongIdAndType("song1", LyricsType.Unsynced.name) } returns
            flowOf(Lyrics("song1", LyricsType.Unsynced.name, "my own text", isEdited = true))

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Unsynced)

        assertEquals(1, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.upserts.size)
    }

    @Test
    fun `fetched lyrics replace a stored row that is edited but emptied`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = { Result.success(LrcLib.LyricsVariants(null, LrcLib.Lyrics("fetched text"))) }
        every { fixture.lyricsDao.findBySongIdAndType("song1", LyricsType.Unsynced.name) } returns
            flowOf(Lyrics("song1", LyricsType.Unsynced.name, "", isEdited = true))

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Unsynced)

        assertEquals(1, fixture.upserts.size)
        assertEquals("fetched text", fixture.upserts.first().data)
        assertEquals(false, fixture.upserts.first().isEdited)
    }

    @Test
    fun `Auto prioritizes KuGou synced over LRCLIB plain text`() =
        lyricsFetchWorkerAutoScenarios.`Auto prioritizes KuGou synced over LRCLIB plain text`()

    @Test
    fun `Auto reuses the successful LRCLIB response for plain text after KuGou misses`() =
        lyricsFetchWorkerAutoScenarios.`Auto reuses the successful LRCLIB response for plain text after KuGou misses`()

    @Test
    fun `Auto retries a failed LRCLIB search after KuGou misses`() =
        lyricsFetchWorkerAutoScenarios.`Auto retries a failed LRCLIB search after KuGou misses`()

    @Test
    fun `Auto reaches YouTube after both LRCLIB searches time out`() =
        lyricsFetchWorkerAutoScenarios.`Auto reaches YouTube after both LRCLIB searches time out`()

    @Test
    fun `Auto continues from null synced responses to the enabled plain text source`() =
        lyricsFetchWorkerAutoScenarios.`Auto continues from null synced responses to the enabled plain text source`()

    @Test
    fun `Auto can reach YouTube without a track duration`() =
        lyricsFetchWorkerAutoScenarios.`Auto can reach YouTube without a track duration`()

    @Test
    fun `Sync with only LrcLib enabled ignores plain text`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        fixture.lrcLibResponse = { Result.success(LrcLib.LyricsVariants(null, LrcLib.Lyrics("Untimed lyrics"))) }

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Synced, setOf(LyricsProvider.LrcLib))

        coVerify(exactly = 0) { BetterLyrics.fetchTTML(any(), any(), any(), any()) }
        assertEquals(1, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
        assertEquals(0, fixture.innertubeLyricsCalls)
        assertTrue(fixture.upserts.isEmpty())
    }

    @Test
    fun `provider cancellation stops Auto before the next source`() =
        lyricsFetchWorkerAutoScenarios.`provider cancellation stops Auto before the next source`()

    @Test
    fun `Sync projects BetterLyrics word timings to line timings`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body><div>
                <p begin="00:00:01.000" end="00:00:03.000">
                  <span begin="00:00:01.000" end="00:00:02.000">Hello</span>
                  <span begin="00:00:02.000" end="00:00:03.000">world</span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        coEvery { BetterLyrics.fetchTTML(any(), any(), any(), any()) } returns ttml

        fixture.fetch(fixture.worker(testScheduler), LyricsType.Synced, setOf(LyricsProvider.BetterLyrics))

        val row = fixture.upserts.single()
        assertEquals(LyricsType.Synced.name, row.type)
        assertTrue(row.data.orEmpty().startsWith("[00:01.00]"))
        assertTrue(row.data.orEmpty().lineSequence().none { it.startsWith("<") })
    }

    @Test
    fun `Auto stores a line-only BetterLyrics result as Synced`() =
        lyricsFetchWorkerAutoScenarios.`Auto stores a line-only BetterLyrics result as Synced`()

    @Test
    fun `Auto preserves a manual Sync edit when BetterLyrics only finds line timings`() =
        lyricsFetchWorkerAutoScenarios.`Auto preserves a manual Sync edit when BetterLyrics only finds line timings`()

    @Test
    fun `reopening a completed empty search reports that no lyrics are available`() =
        lyricsFetchWorkerAutoScenarios.`reopening a completed empty search reports that no lyrics are available`()

    @Test
    fun `manually retrying Auto can replace a fresh result and stops at first success`() =
        lyricsFetchWorkerAutoScenarios.`manually retrying Auto can replace a fresh result and stops at first success`()

    @Test
    fun `reopening Auto after all enabled sources miss does not try them again`() =
        lyricsFetchWorkerAutoScenarios.`reopening Auto after all enabled sources miss does not try them again`()
}
