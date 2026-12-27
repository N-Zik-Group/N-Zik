package app.n_zik.android.integration.audiobar.waveform

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.datasource.cache.Cache
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.TreeSet

class WaveformExtractorNoCacheTest {

    @Test
    fun lateStreamingCompletionWakesOnlyTheWaitingWaveform() = runTest {
        val revisions = MutableStateFlow<Long?>(null)
        var complete = false
        var attempts = 0
        val samples = WaveformResult.Success(listOf(1, 2))
        val waiting = async {
            WaveformExtractor.staticWaveform(revisions, { complete }) {
                attempts++
                if (complete) samples else WaveformResult.NoCache
            }
        }
        testScheduler.runCurrent()
        revisions.value = 1L
        testScheduler.advanceUntilIdle()
        assertEquals(1, attempts)
        complete = true
        revisions.value = 2L
        assertEquals(samples, waiting.await())
        assertEquals(2, attempts)
        assertEquals(0, revisions.subscriptionCount.value)
    }

    @Test
    fun partialStreamCompletingAfterAllStartupAttemptsStillGetsItsWaveform() = runTest {
        var attempts = 0
        val samples = WaveformResult.Success(listOf(3, 5))
        val result = WaveformExtractor.staticWaveform(flowOf(7L), { attempts == 6 }) {
            if (++attempts <= 6) WaveformResult.NotReady else samples
        }
        assertEquals(samples, result)
        assertEquals(7, attempts)
    }

    @Test
    fun leavingTheTrackDetachesTheCacheObserverWithoutNewWork() = runTest {
        val revisions = MutableStateFlow(1)
        var attempts = 0
        val waiting = async {
            WaveformExtractor.staticWaveform(revisions, { false }) {
                attempts++
                WaveformResult.NoCache
            }
        }
        testScheduler.runCurrent()
        assertEquals(1, revisions.subscriptionCount.value)
        waiting.cancelAndJoin()
        revisions.value = 2
        testScheduler.runCurrent()
        assertEquals(1, attempts)
        assertEquals(0, revisions.subscriptionCount.value)
    }

    @Test
    fun `caches with no spans returns NoCache`(@TempDir tempDir: File) = runTest {
        val context = mockk<Context>()
        every { context.filesDir } returns tempDir
        every { context.cacheDir } returns tempDir
        // The waveform dir is profile-aware (spec-profile-data-separation): the active profile
        // and its sharing flags come from the plain profile_preferences store.
        val profilePrefs = mockk<SharedPreferences>()
        every { profilePrefs.getString(any(), any()) } returns null
        every { profilePrefs.getBoolean(any(), any()) } returns false
        every { context.getSharedPreferences(any(), any()) } returns profilePrefs

        val emptyCache = mockk<Cache>()
        every { emptyCache.getCachedSpans(any()) } returns TreeSet()

        val result = WaveformExtractor.getOrExtractWaveform(context, "media-2", listOf(emptyCache))

        assertEquals(WaveformResult.NoCache, result)
    }
}
