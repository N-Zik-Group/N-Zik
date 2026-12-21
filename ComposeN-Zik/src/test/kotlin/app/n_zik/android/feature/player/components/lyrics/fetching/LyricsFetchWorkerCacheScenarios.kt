package app.n_zik.android.feature.player.components.lyrics.fetching

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

import app.n_zik.android.betterlyrics.BetterLyrics
import app.n_zik.android.betterlyrics.TTMLParser
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockkObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.lrclib.LrcLib

internal class LyricsFetchWorkerCacheScenarios(
    private val fixture: LyricsWorkerTestFixture,
) {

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
}
