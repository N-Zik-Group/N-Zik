package app.n_zik.android.playback.services

import java.security.MessageDigest

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.NoOpCacheEvictor
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
