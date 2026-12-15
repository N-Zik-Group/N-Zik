package app.n_zik.android.playback.services

import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.NoOpCacheEvictor
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
class LegacySabrIntegrityTest : AudioCacheFixture() {
    @Test
    @Config(sdk = [24, 25, 26])
    fun `overlapping availability reads share one scan and the next open reads again`() {
        withCache { cache ->
            writeCacheSpan(cache, SONG_ID, ByteArray(4096))
            val reads = AtomicInteger()
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            fun scan(use: DigestUse) = SabrIntegrity.verify(cache, SONG_ID, "same", use) {
                assertFalse(Thread.holdsLock(cache))
                reads.incrementAndGet()
                entered.countDown()
                assertTrue(release.await(10, TimeUnit.SECONDS))
                true
            }
            val first = FutureTask { scan(DigestUse.Availability) }
            val second = FutureTask { scan(DigestUse.Availability) }
            Thread(first).start()
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS))
                val follower = Thread(second).apply { start() }
                val start = System.nanoTime()
                while (follower.state != Thread.State.WAITING && System.nanoTime() - start < 5_000_000_000L) {
                    Thread.sleep(1)
                }
                assertEquals(Thread.State.WAITING, follower.state)
            } finally {
                release.countDown()
            }
            assertTrue(first.get(5, TimeUnit.SECONDS))
            assertTrue(second.get(5, TimeUnit.SECONDS))
            assertEquals(1, reads.get())
            assertTrue(scan(DigestUse.Open))
            assertEquals(2, reads.get())
        }
    }

    @Test
    @Config(sdk = [24, 25, 26])
    fun `coarse timestamps cannot hide corruption or a repair before retirement`() {
        withCache { cache ->
            val bytes = ByteArray(32 * 1024) { it.toByte() }
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
            val identity = "251|audio/webm|${bytes.size}|sabr:123:$digest"
            val rendition = PlaybackRendition(identity, "HIGH", checkNotNull(formatFromRepresentation(SONG_ID, identity)))
            cache.storeStreamingRendition(SONG_ID, rendition)
            writeCacheSpan(cache, SONG_ID, bytes)
            val file = checkNotNull(cache.getCachedSpans(SONG_ID).single().file)
            val time = file.lastModified()
            assertTrue(file.setLastModified(time))
            assertTrue(cache.verifySabrDigest(SONG_ID, identity, DigestUse.Probe))
            file.writeBytes(ByteArray(bytes.size))
            assertTrue(file.setLastModified(time))
            assertFalse(cache.verifySabrDigest(SONG_ID, identity, DigestUse.Open))
            assertNull(cache.verifiedCompleteStreamingLength(SONG_ID, rendition))
            assertTrue(StreamingCacheChanges.isRejected(cache, SONG_ID, identity))
            file.writeBytes(bytes)
            assertTrue(file.setLastModified(time))
            assertFalse(StreamingCacheChanges.isRejected(cache, SONG_ID, identity))
            assertTrue(cache.verifySabrDigest(SONG_ID, identity, DigestUse.Availability))
        }
    }

    // Wait for the service dispatcher to retire the entry after the last reader releases it.
    @Test
    @Config(sdk = [24, 25, 26])
    fun `availability alone retires corrupt coarse spans after the last reader`() = runBlocking {
        val changes = StreamingCacheChanges()
        withCache(changes.evictor(NoOpCacheEvictor())) { cache ->
            val bytes = ByteArray(32 * 1024) { it.toByte() }
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
            val identity = "251|audio/webm|${bytes.size}|sabr:123:$digest"
            val rendition = PlaybackRendition(identity, "HIGH", checkNotNull(formatFromRepresentation(SONG_ID, identity)))
            cache.storeStreamingRendition(SONG_ID, rendition)
            writeCacheSpan(cache, SONG_ID, bytes)
            val file = checkNotNull(cache.getCachedSpans(SONG_ID).single().file)
            val time = file.lastModified()
            assertTrue(file.setLastModified(time))
            assertTrue(cache.verifySabrDigest(SONG_ID, identity))
            changes.observe(cache, this)
            try {
                val revisions = changes.state.filterNotNull()
                withTimeout(5_000) { revisions.first { it.bytes == bytes.size.toLong() } }
                StreamingCacheReaders.acquire(cache, SONG_ID).use {
                    assertTrue(cache.hasAvailableStreamingEntry(SONG_ID))
                    file.writeBytes(ByteArray(bytes.size))
                    assertTrue(file.setLastModified(time))
                    assertFalse(cache.hasAvailableStreamingEntry(SONG_ID))
                    assertTrue(file.exists())
                }
                withTimeout(5_000) { revisions.first { it.bytes == 0L } }
                assertFalse(file.exists())
            } finally {
                synchronized(cache) { changes.close() }
            }
        }
    }
}
