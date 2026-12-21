package app.n_zik.android.feature.player.components.lyrics.fetching

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

import androidx.media3.common.C
import app.n_zik.android.betterlyrics.BetterLyrics
import app.n_zik.android.betterlyrics.TTMLParser
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.feature.player.components.lyrics.rendering.parseSyncedSentences
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.kugou.KuGou
import app.n_zik.lrclib.LrcLib

class LyricsFetchWorkerTest {

    @Test
    fun `Auto download upgrades cached plain lyrics only through enabled missing formats`() = runTest {
        fixture.setupMocks()
        var calls = 0
        fixture.timedLyrics = {
            calls++
            "[00:01.00]First line"
        }
        val worker = fixture.worker(testScheduler)
        val plain = setOf(LyricsType.Unsynced.name)
        suspend fun preload(provider: LyricsProvider, cache: Set<String>) = worker.preload(
            LyricsType.Auto, setOf(provider), "abcdefghijk", "Artist", "Title", 3000L, cache,
        )
        assertEquals(LyricsType.Synced.name, preload(LyricsProvider.YouTubeMusic, plain)?.type)
        assertEquals(null, preload(LyricsProvider.YouTubeMusic, plain + LyricsType.Synced.name))
        assertEquals(null, preload(LyricsProvider.YouTube, plain))
        assertEquals(1, calls)
        assertEquals(0, fixture.innertubeLyricsCalls)
        assertEquals(0, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
    }

    @Test
    fun `download respects both YouTube only selections and rejects local ids`() = runTest {
        fixture.setupMocks()
        fixture.timedLyrics = { "[00:01.00]First line" }
        fixture.innertubeLyricsResult = Result.success("Plain")
        val worker = fixture.worker(testScheduler)
        suspend fun preload(provider: LyricsProvider, id: String = "abcdefghijk") =
            worker.preload(LyricsType.Auto, setOf(provider), id, "Artist", "Title", 3000L)
        assertEquals(LyricsType.Synced.name, preload(LyricsProvider.YouTubeMusic)?.type)
        assertEquals("Plain", preload(LyricsProvider.YouTube)?.data)
        assertEquals(null, preload(LyricsProvider.YouTube, "local:123"))
        assertEquals(1, fixture.innertubeLyricsCalls)
        assertEquals(0, fixture.lrcLibSearchCalls)
        assertEquals(0, fixture.kuGouLyricsCalls)
    }

    @Test
    fun `YouTube Music is independently selectable and saves line timing by video ID`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val source = LyricsProvider.YouTubeMusic
        assertTrue(source in LyricsProvider.availableFor(LyricsType.Auto))
        assertTrue(source in LyricsProvider.availableFor(LyricsType.Synced))
        assertTrue(source !in LyricsProvider.availableFor(LyricsType.Karaoke))
        assertEquals(setOf(LyricsProvider.YouTube), LyricsProvider.decode(LyricsType.Auto, "YouTube"))
        fixture.timedLyrics = { id ->
            assertEquals("abcdefghijk", id)
            LyricsFileCodec.fromYouTubeMusic(com.metrolist.innertubex.pages.SyncedLyrics(
                listOf(com.metrolist.innertubex.pages.LyricLine("First line", 61_250L, 65_000L))
            ))
        }
        fixture.fetch(fixture.worker(testScheduler), LyricsType.Synced, setOf(source), mediaId = "abcdefghijk") {
            error("Video ID lookup must not wait for track duration")
        }
        val saved = fixture.upserts.single()
        assertEquals(LyricsType.Synced.name, saved.type)
        val line = parseSyncedSentences(saved.data.orEmpty()).last()
        assertEquals(61_250L, line.timeMs)
        assertEquals("First line", line.text)
        assertEquals(0, fixture.innertubeLyricsCalls)
    }

    @Test
    fun `Auto uses only timed YouTube Music without a title and retries metadata after a miss`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val id = "abcdefghijk"
        val calls = mutableListOf<String>()
        fixture.timedLyrics = {
            calls.add(it)
            null
        }
        val worker = fixture.worker(testScheduler)
        fixture.fetch(worker, LyricsType.Auto, mediaId = id, title = null) { error("No duration needed") }
        assertEquals(listOf(id), calls)
        assertEquals(0, fixture.innertubeLyricsCalls)
        assertEquals(0, fixture.lrcLibSearchCalls)
        fixture.lrcLibResponse = { Result.success(LrcLib.LyricsVariants(LrcLib.Lyrics("[00:01.00]Line"), null)) }
        fixture.fetch(worker, LyricsType.Auto, mediaId = id)
        assertEquals(1, fixture.lrcLibSearchCalls)
        assertEquals(LyricsType.Synced.name, fixture.upserts.single().type)
    }

    @Test
    fun `titleless Sync requires an enabled provider and a valid ID`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val id = "abcdefghijk"
        val calls = mutableListOf<String>()
        fixture.timedLyrics = {
            calls.add(it)
            "[00:01.00]Line"
        }
        val worker = fixture.worker(testScheduler)
        fixture.fetch(worker, LyricsType.Synced, setOf(LyricsProvider.LrcLib), mediaId = id, title = null)
        fixture.fetch(worker, LyricsType.Synced, mediaId = "local", title = null)
        assertTrue(calls.isEmpty())
        fixture.fetch(worker, LyricsType.Synced, mediaId = id, title = " ") { error("No duration needed") }
        assertEquals(listOf(id), calls)
        assertEquals(LyricsType.Synced.name, fixture.upserts.single().type)
    }

    private val lyricsFetchWorkerCacheScenarios by lazy {
        LyricsFetchWorkerCacheScenarios(fixture)
    }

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
    fun `edited lyrics already stored trigger no network call and no write in their own mode`() =
        lyricsFetchWorkerCacheScenarios.`edited lyrics already stored trigger no network call and no write in their own mode`()

    @Test
    fun `edited row with expired TTL triggers no fetch and no write`() =
        lyricsFetchWorkerCacheScenarios.`edited row with expired TTL triggers no fetch and no write`()

    @Test
    fun `fetch stamps lastFetchedAt on the written row`() =
        lyricsFetchWorkerCacheScenarios.`fetch stamps lastFetchedAt on the written row`()

    @Test
    fun `expired word-timed row is re-fetched and overwritten with a fresh stamp`() =
        lyricsFetchWorkerCacheScenarios.`expired word-timed row is re-fetched and overwritten with a fresh stamp`()

    @Test
    fun `expired word-timed cache is retained when its provider fails`() =
        lyricsFetchWorkerCacheScenarios.`expired word-timed cache is retained when its provider fails`()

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
    fun `empty LrcLib result does not wipe an existing non-empty unsynced row`() =
        lyricsFetchWorkerCacheScenarios.`empty LrcLib result does not wipe an existing non-empty unsynced row`()

    @Test
    fun `empty LrcLib synced result does not wipe an existing non-empty synced row`() =
        lyricsFetchWorkerCacheScenarios.`empty LrcLib synced result does not wipe an existing non-empty synced row`()

    @Test
    fun `fetched lyrics do not overwrite an edit saved while the fetch was in flight`() =
        lyricsFetchWorkerCacheScenarios.`fetched lyrics do not overwrite an edit saved while the fetch was in flight`()

    @Test
    fun `fetched lyrics replace a stored row that is edited but emptied`() =
        lyricsFetchWorkerCacheScenarios.`fetched lyrics replace a stored row that is edited but emptied`()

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
