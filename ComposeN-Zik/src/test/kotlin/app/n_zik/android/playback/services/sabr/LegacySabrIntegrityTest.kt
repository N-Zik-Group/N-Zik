package app.n_zik.android.playback.services.sabr

import java.io.FilterInputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

import android.system.Os
import android.system.StructStat
import android.system.StructTimespec
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.NoOpCacheEvictor
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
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

import app.n_zik.android.playback.services.cache.AudioCacheFixture
import app.n_zik.android.playback.services.cache.StreamingCacheChanges
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.cache.hasAvailableStreamingEntry
import app.n_zik.android.playback.services.cache.verifiedCompleteStreamingLength
import app.n_zik.android.playback.services.streaming.PlaybackRendition
import app.n_zik.android.playback.services.streaming.formatFromRepresentation
import app.n_zik.android.playback.services.streaming.storeStreamingRendition

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class LegacySabrIntegrityTest : AudioCacheFixture() {
    @Test
    fun `overlapping availability reads share one scan and the next open reads again`() {
        for (size in listOf(512 * 1024, 8 * 1024 * 1024)) withCache { cache ->
            val payload = ByteArray(size) { it.toByte() }
            val digest = MessageDigest.getInstance("SHA-256").digest(payload).toHexString()
            val key = "legacy-$size"
            writeCacheSpan(cache, key, payload)
            val scans = AtomicInteger()
            val bytes = AtomicInteger()
            val reads = AtomicInteger()
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            fun scan(use: DigestUse) = SabrIntegrity.verify(cache, key, "sabr:$digest", use) {
                assertFalse(Thread.holdsLock(cache))
                cache.sabrPayloadMatches(key, digest) { file ->
                    scans.incrementAndGet()
                    object : FilterInputStream(file.inputStream()) {
                        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                            val count = super.read(buffer, offset, length)
                            if (count > 0) {
                                bytes.addAndGet(count)
                                reads.incrementAndGet()
                                if (scans.get() == 3 && entered.count > 0) {
                                    entered.countDown()
                                    assertTrue(release.await(10, TimeUnit.SECONDS))
                                }
                            }
                            return count
                        }
                    }
                }
            }
            fun assertVolume(expectedScans: Int) {
                assertEquals(expectedScans, scans.get())
                assertEquals(expectedScans * size, bytes.get())
                assertEquals(expectedScans * size / DEFAULT_BUFFER_SIZE, reads.get())
            }
            repeat(2) { assertTrue(scan(DigestUse.Availability)) }
            assertVolume(2)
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
            assertVolume(3)
            assertTrue(scan(DigestUse.Open))
            assertVolume(4)
        }
    }

    @Test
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

    @Test
    @Config(sdk = [27])
    fun `Android 8 point 1 reuses a scan only while the precise change time is unchanged`() {
        withCache { cache ->
            writeCacheSpan(cache, SONG_ID, ByteArray(128))
            val file = checkNotNull(cache.getCachedSpans(SONG_ID).single().file)
            var nanos = 1L
            var scans = 0
            fun available() = SabrIntegrity.verify(cache, SONG_ID, "sabr:stamp", DigestUse.Availability) {
                scans++
                true
            }
            mockkStatic(Os::class)
            try {
                every { Os.stat(file.absolutePath) } answers {
                    val time = StructTimespec(100L, nanos)
                    StructStat(0L, 1L, 0, 1L, 0, 0, 0L, 128L, time, time, time, 4096L, 1L)
                }
                assertTrue(available())
                assertTrue(available())
                assertEquals(1, scans)
                nanos++
                assertTrue(available())
                assertEquals(2, scans)
            } finally {
                unmockkStatic(Os::class)
            }
        }
    }

    // Wait for the service dispatcher to retire the entry after the last reader releases it.
    @Test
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
