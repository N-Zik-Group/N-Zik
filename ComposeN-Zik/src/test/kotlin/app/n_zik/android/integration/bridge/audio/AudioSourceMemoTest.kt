package app.n_zik.android.integration.bridge.audio

import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

import app.n_zik.android.bridge.AudioQuality

class AudioSourceMemoTest {
    @Test
    fun `cancelled waiter leaves one opening until the remaining callers finish`() = runTest {
        val memo = AudioSourceMemo()
        val gate = CompletableDeferred<Unit>()
        fun request() = async(start = CoroutineStart.UNDISPATCHED) {
            memo.getOrOpen("track", AudioQuality.AUTO) {
                gate.await()
                AudioOpenResult.Ready(mockk<AudioByteSource>())
            } as AudioOpenResult.Ready
        }
        val head = request()
        request().cancelAndJoin()
        val get = request()
        assertEquals(1, memo.activeKeyCount)
        gate.complete(Unit)
        assertSame(head.await().source, get.await().source)
        assertEquals(0, memo.activeKeyCount)
        repeat(128) {
            memo.getOrOpen("failed-$it", AudioQuality.AUTO) { AudioOpenResult.UpstreamFailed }
        }
        assertEquals(0, memo.activeKeyCount)
    }
}
