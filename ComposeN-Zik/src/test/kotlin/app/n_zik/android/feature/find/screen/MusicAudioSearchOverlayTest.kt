package app.n_zik.android.feature.find.screen

import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.feature.recognition.RecognizedTrack

@OptIn(ExperimentalCoroutinesApi::class)
class MusicAudioSearchOverlayTest {
    @Test
    fun `sample eligibility checks elapsed time audio data and the matching flag`() {
        val samples = byteArrayOf(1, 2)
        assertFalse(canMatchRecording(2, samples, lastAttempt = 0, matching = false))
        assertFalse(canMatchRecording(3, byteArrayOf(), lastAttempt = 0, matching = false))
        assertTrue(canMatchRecording(3, samples, lastAttempt = 0, matching = false))
        assertFalse(canMatchRecording(4, samples, lastAttempt = 3, matching = false))
        assertFalse(canMatchRecording(5, samples, lastAttempt = 3, matching = true))
        assertTrue(canMatchRecording(5, samples, lastAttempt = 3, matching = false))
    }

    @Test
    fun `a late result from a timed out attempt cannot replace the retry`() = runTest {
        val samples = byteArrayOf(1, 2)
        val results = mutableListOf<RecognizedTrack?>()
        lateinit var delayed: Continuation<RecognizedTrack?>
        var returned = false
        val buffer = MutableStateFlow(ByteArray(0))
        val first = RecognitionAttempt(this, buffer, {}, { _, _ ->
            // The blocking recognizer can return even after the caller was cancelled.
            suspendCoroutine<RecognizedTrack?> { delayed = it }.also { returned = true }
        }) { results.add(it) }
        buffer.value = samples
        first.analyze(3)
        advanceTimeBy(12_000L)
        runCurrent()
        val atTimeout = results.toList()

        val response = CompletableDeferred<RecognizedTrack>()
        buffer.value = ByteArray(0)
        val retry = RecognitionAttempt(this, buffer, {}, { _, _ -> response.await() }) { results.add(it) }
        buffer.value = samples
        retry.analyze(3)
        runCurrent()
        delayed.resume(RecognizedTrack("Old", "First"))
        runCurrent()
        assertTrue(returned)
        assertEquals(listOf(null), atTimeout)
        assertEquals(atTimeout, results)

        val expected = RecognizedTrack("Current", "Second")
        response.complete(expected)
        advanceUntilIdle()
        assertEquals(listOf(null, expected), results)
    }

    @Test
    fun `stop cancels the active analysis and timer without starting another request`() = runTest {
        val calls = mutableListOf<Int>()
        val results = mutableListOf<RecognizedTrack?>()
        var cancelled = false
        val buffer = MutableStateFlow(ByteArray(0))
        val attempt = RecognitionAttempt(this, buffer, {}, { seconds, _ ->
            calls.add(seconds)
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }) { results.add(it) }
        buffer.value = byteArrayOf(1, 2)
        attempt.analyze(3)
        runCurrent()
        attempt.analyze(5)
        runCurrent()
        attempt.stop()
        runCurrent()
        attempt.analyze(7)
        advanceUntilIdle()
        assertTrue(cancelled)
        assertEquals(listOf(3), calls)
        assertTrue(results.isEmpty())
    }

    @Test
    fun `fast retry ignores old samples until reset and matches fresh audio at three seconds`() = runTest {
        val buffer = MutableStateFlow(byteArrayOf(1, 2))
        val calls = mutableListOf<Pair<Int, ByteArray>>()
        var starts = 0
        val retry = RecognitionAttempt(this, buffer, { starts++ }, { seconds, audio ->
            calls.add(seconds to audio)
            null
        }) {}
        retry.analyze(12)
        runCurrent()
        buffer.value = byteArrayOf(1, 2, 3, 4)
        retry.analyze(13)
        runCurrent()
        assertEquals(0, starts)
        assertTrue(calls.isEmpty())

        buffer.value = ByteArray(0)
        runCurrent()
        assertEquals(1, starts)
        val fresh = byteArrayOf(5, 6)
        buffer.value = fresh
        retry.analyze(3)
        runCurrent()
        assertEquals(listOf(3 to fresh), calls)
        retry.stop()
    }

    @Test
    fun `stop and timeout retire pending starts even before the buffer resets`() = runTest {
        val buffer = MutableStateFlow(byteArrayOf(1, 2))
        val results = mutableListOf<RecognizedTrack?>()
        var starts = 0
        fun retry() = RecognitionAttempt(this, buffer, { starts++ }, { _, _ -> null }) { results.add(it) }
        retry().stop()
        retry()
        advanceTimeBy(12_000L)
        runCurrent()
        buffer.value = ByteArray(0)
        advanceUntilIdle()
        assertEquals(0, starts)
        assertEquals(listOf(null), results)
    }
}
