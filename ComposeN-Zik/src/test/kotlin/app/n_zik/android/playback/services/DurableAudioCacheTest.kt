package app.n_zik.android.playback.services

import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.test.core.app.ApplicationProvider
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import com.metrolist.innertubex.sabr.SabrFormatId
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.models.Format

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DurableAudioCacheTest {
    @Rule @JvmField val folder = TemporaryFolder()

    @Test
    fun `verified capture publishes measured bytes and exact representation only`() {
        withCache { cache ->
            val audio = completeCapture()
            cache.publishVerifiedSabr(audio) {}
            assertEquals(6L, cache.completeStreamingLength(SONG_ID))
            assertEquals(audio.rendition.identity, cache.streamingRendition(SONG_ID)?.identity)
            assertEquals("HIGH", cache.streamingRendition(SONG_ID)?.quality)

            assertTrue(cache.matchesSabrDigest(SONG_ID, audio.rendition.identity))
            val alternative = completeCapture(lastByte = 8)
            assertNotEquals(audio.rendition.identity, alternative.rendition.identity)
            cache.publishVerifiedSabr(alternative) {}
            assertEquals(audio.rendition.identity, cache.streamingRendition(SONG_ID)?.identity)
        }
    }

    @Test
    fun `download alternate reuses the requested cached quality without opening upstream`() {
        withCache { cache ->
            val cached = byteArrayOf(1, 2, 3)
            val upstream = byteArrayOf(7, 8, 9)
            val format = Format(SONG_ID, itag = 251, mimeType = "audio/webm", contentLength = 3L, lastModified = 444L)
            val identity = "251|audio/webm|3|444"
            writeCacheSpan(cache, SONG_ID, cached)
            cache.storeStreamingRendition(SONG_ID, PlaybackRendition(identity, "HIGH", format))

            fun copy(quality: String, previous: String? = null): ByteArray {
                val source = DownloadAlternateDataSource(ByteArrayDataSource(upstream), {}, { true }) {
                    selectPromotionSource(cache, SONG_ID, quality, previous, onOpened = {
                        assertEquals(identity, it.identity)
                    }) { true }
                }
                try {
                    assertEquals(3L, source.open(DataSpec.Builder().setUri("https://example.test/unused").build()))
                    return ByteArray(3).also { assertEquals(3, source.read(it, 0, it.size)) }
                } finally {
                    source.close()
                }
            }

            assertArrayEquals(cached, copy("HIGH"))
            assertArrayEquals(cached, copy("HIGH", identity))
            assertArrayEquals(upstream, copy("LOW"))
            assertArrayEquals(upstream, copy("HIGH", "250|audio/webm|3|445"))
        }
    }

    @Test
    fun `progressive coverage measures committed bytes of the exact selected rendition`() = runTest {
        withCache { cache ->
            val identity = "251|audio/webm|10|444"
            val format = checkNotNull(formatFromRepresentation(SONG_ID, identity))
            val source = PlaybackAudioSourceInfo(
                SONG_ID, PlaybackSourceType.Stream, format, streamTransport = PlaybackTransportKind.Progressive,
                storedRepresentation = identity,
            )
            val coverage = checkNotNull(source.progressiveCacheCoverage())
            val revisions = flowOf(StreamingCacheChanges.Snapshot(3L, 1L))
            cache.storeStreamingRendition(SONG_ID, PlaybackRendition(identity, "HIGH", format))

            assertNull(cache.observePlaybackCacheCoverage(revisions, coverage) { true }.first())
            writeCacheSpan(cache, SONG_ID, byteArrayOf(1, 2, 3))
            assertEquals(3L, cache.observePlaybackCacheCoverage(revisions, coverage) { true }.first())
            assertNull(cache.observePlaybackCacheCoverage(revisions, coverage) { false }.first())
            assertNull(cache.observePlaybackCacheCoverage(revisions, coverage.copy(identity = "250|audio/webm|10|444")) { true }.first())
            assertNull(source.copy(type = PlaybackSourceType.Cached).progressiveCacheCoverage())
            assertNull(source.copy(streamTransport = PlaybackTransportKind.Sabr).progressiveCacheCoverage())
        }
    }

    @Test
    fun `reopening preserves a SABR digest and rejects a same length mutation`() {
        val audio = completeCapture()
        withCache { cache -> cache.publishVerifiedSabr(audio) {} }
        withCache { cache ->
            val rendition = checkNotNull(cache.streamingRendition(SONG_ID))
            assertEquals(123456L, rendition.format.lastModified)
            assertTrue(cache.matchesSabrDigest(SONG_ID, rendition.identity))
            assertEquals(6L, cache.verifiedCompleteStreamingLength(SONG_ID, rendition))
            checkNotNull(cache.getCachedSpans(SONG_ID).single().file).writeBytes(ByteArray(audio.bytes.size))
            assertFalse(cache.matchesSabrDigest(SONG_ID, rendition.identity))
            assertNull(cache.verifiedCompleteStreamingLength(SONG_ID, rendition))
            assertNull(selectPromotionSource(cache, SONG_ID, "HIGH", onOpened = {}) { true })

            cache.publishVerifiedSabr(audio) {}
            assertTrue(cache.matchesSabrDigest(SONG_ID, rendition.identity))
        }
    }

    @Test
    fun `SABR verification preserves the interrupted status and the completed bytes`() {
        withCache { cache ->
            val audio = completeCapture()
            cache.publishVerifiedSabr(audio) {}
            Thread.currentThread().interrupt()
            try {
                assertThrows(InterruptedIOException::class.java) { cache.matchesSabrDigest(SONG_ID, audio.rendition.identity) }
                assertTrue(Thread.currentThread().isInterrupted)
            } finally {
                Thread.interrupted()
            }
            assertTrue(cache.matchesSabrDigest(SONG_ID, audio.rendition.identity))
        }
    }

    @Test
    fun `incomplete or interrupted capture cannot publish bytes`() {
        val capture = capture()
        assertThrows(EOFException::class.java) { capture.finish {} }
        assertThrows(IOException::class.java) {
            capture.append(SabrChunk(byteArrayOf(1), 2L, false, 1, 0L, 10_000L))
        }

        withCache(LeastRecentlyUsedCacheEvictor(6L)) { cache ->
            writeCacheSpan(cache, "existing", ByteArray(6))
            var checks = 0
            assertThrows(InterruptedIOException::class.java) {
                cache.publishVerifiedSabr(completeCapture()) {
                    if (++checks > 1) throw InterruptedIOException("Profile changed")
                }
            }
            assertEquals(6L, cache.cacheSpace)
            assertEquals(6L, cache.getCachedSpans("existing").single().length)
            assertNull(cache.completeStreamingLength(SONG_ID))
            assertNull(cache.streamingRendition(SONG_ID))
        }
    }

    private fun capture(): SabrDurableCapture {
        val bootstrap = mockk<SabrBootstrap> {
            every { videoId } returns SONG_ID
            every { audioFormat } returns SabrFormatId(251, 123456L, "")
            every { mimeType } returns "audio/webm"
            every { contentLengthBytes } returns 6L
            every { durationMs } returns 10_000L
        }
        return checkNotNull(SabrDurableCapture.create(Format(SONG_ID, itag = 251, mimeType = "audio/webm"), bootstrap, "HIGH", 6L))
    }

    private fun completeCapture(lastByte: Byte = 6): VerifiedSabrAudio {
        val capture = capture()
        capture.append(SabrChunk(byteArrayOf(1, 2), 0L, true, null, null, null))
        capture.append(SabrChunk(byteArrayOf(3, 4), 2L, false, 1, 0L, 5_000L))
        capture.append(SabrChunk(byteArrayOf(5, lastByte), 4L, false, 2, 5_000L, 5_000L))
        return capture.finish { assertEquals(6, it.size) }
    }

    private fun writeCacheSpan(cache: SimpleCache, key: String, bytes: ByteArray) {
        val length = bytes.size.toLong()
        val hole = cache.startReadWrite(key, 0L, length)
        try {
            val file = cache.startFile(key, 0L, length)
            file.writeBytes(bytes)
            cache.commitFile(file, length)
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }

    private inline fun withCache(evictor: CacheEvictor = NoOpCacheEvictor(), test: (SimpleCache) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = SimpleCache(folder.root, evictor, StandaloneDatabaseProvider(context))
        try {
            test(cache)
        } finally {
            cache.release()
        }
    }

    private companion object {
        const val SONG_ID = "abcdefghijk"
    }
}
