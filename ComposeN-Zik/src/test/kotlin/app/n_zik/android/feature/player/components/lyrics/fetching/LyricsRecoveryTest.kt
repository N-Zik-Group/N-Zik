package app.n_zik.android.feature.player.components.lyrics.fetching

import java.net.UnknownHostException
import kotlin.time.Duration.Companion.seconds

import io.mockk.unmockkAll
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.lrclib.LrcLib
import app.n_zik.lrclib.models.Track

class LyricsRecoveryTest {
    private val fixture = LyricsWorkerTestFixture()

    @AfterEach
    fun tearDown() {
        unmockkAll()
        LyricsFetchWorkerRequestFixture.resetGlobals()
    }

    @Test
    fun `a transport failure remains eligible while a real miss is remembered`() = runTest {
        fixture.setupMocks()
        LyricsFetchWorkerRequestFixture.resetGlobals()
        val worker = fixture.worker(testScheduler)
        fixture.lrcLibResponse = { Result.failure(UnknownHostException()) }
        suspend fun fetch() = fixture.fetch(worker, LyricsType.Synced, setOf(LyricsProvider.LrcLib))
        fetch()
        assertEquals(null, globalLastSyncedAttemptMediaId)
        fixture.lrcLibResponse = { Result.success(LrcLib.LyricsVariants(null, null)) }
        fetch()
        fetch()
        assertEquals(2, fixture.lrcLibSearchCalls)
        assertEquals("song1", globalLastSyncedAttemptMediaId)
    }

    @Test
    fun `LRCLIB ranks matching cuts before unknown duration and rejects incompatible cuts`() {
        fun cut(seconds: Long) = Track(seconds, "Song", "Song", "Artist", "Album", JsonPrimitive(seconds), false, "Line", null)
        val cuts = listOf(cut(250), cut(0), cut(202), cut(200))
        assertEquals(cut(200), LrcLib.selectTrack(cuts, 200.seconds))
        assertEquals(cut(0), LrcLib.selectTrack(cuts.take(2), 200.seconds))
        assertEquals(null, LrcLib.selectTrack(cuts.take(1), 200.seconds))
        assertEquals(cut(250), LrcLib.selectTrack(cuts, 0.seconds))
    }
}
