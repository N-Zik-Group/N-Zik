package app.n_zik.android.playback.services.cache

import java.io.IOException

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.playback.services.download.removeRedundantStreamingCopyWhenIdle

@UnstableApi
class StreamingCacheReadersReservationTest {
    @Test
    fun `offline reader and asynchronous cleanup cannot overlap on a cache key`() {
        val cache = mockk<Cache>()
        StreamingCacheReaders.acquire(cache, "offline").use {
            assertNull(StreamingCacheReaders.reserveIdle(cache, setOf("offline")))
        }

        checkNotNull(StreamingCacheReaders.reserveIdle(cache, setOf("offline"))).use {
            assertTrue(StreamingCacheReaders.isReserved(cache, "offline"))
            assertNull(StreamingCacheReaders.reserveIdle(cache, setOf("offline")))
            assertThrows(IOException::class.java) { StreamingCacheReaders.acquire(cache, "offline") }
            StreamingCacheReaders.acquire(cache, "another").close()
        }

        assertFalse(StreamingCacheReaders.isReserved(cache, "offline"))
        StreamingCacheReaders.acquire(cache, "offline").close()
    }

    @Test
    fun `redundant streaming bytes wait for their own reader before removal`() = runTest {
        val cache = mockk<Cache>(relaxed = true)
        every { cache.getCachedSpans("cached-track").isEmpty() } returns false
        val reader = StreamingCacheReaders.acquire(cache, "cached-track")
        val cleanup = async(start = CoroutineStart.UNDISPATCHED) {
            removeRedundantStreamingCopyWhenIdle(cache, "cached-track", isCurrent = { true }) { evict -> evict() }
        }

        try {
            StreamingCacheReaders.acquire(cache, "another-track").close()
            assertFalse(cleanup.isCompleted)
            verify(exactly = 0) { cache.removeResource(any()) }
        } finally {
            reader.close()
        }

        assertTrue(cleanup.await())
        verify(exactly = 1) { cache.removeResource("cached-track") }
        verify(exactly = 0) { cache.removeResource("another-track") }
    }

    @Test
    fun `a download that fails final verification does not erase the cached source`() = runTest {
        val cache = mockk<Cache>(relaxed = true)
        every { cache.getCachedSpans("cached-track").isEmpty() } returns false
        val reader = StreamingCacheReaders.acquire(cache, "cached-track")
        var verified = true
        val cleanup = async(start = CoroutineStart.UNDISPATCHED) {
            removeRedundantStreamingCopyWhenIdle(cache, "cached-track", isCurrent = { true }) { evict -> verified && evict() }
        }

        verified = false
        reader.close()

        assertFalse(cleanup.await())
        verify(exactly = 0) { cache.removeResource(any()) }
    }
}
