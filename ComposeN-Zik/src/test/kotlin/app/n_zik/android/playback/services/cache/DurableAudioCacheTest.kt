package app.n_zik.android.playback.services.cache

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.test.core.app.ApplicationProvider
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import com.metrolist.innertubex.sabr.SabrFormatId
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.services.download.DownloadAlternateDataSource
import app.n_zik.android.playback.services.download.DownloadRepresentationMismatch
import app.n_zik.android.playback.services.download.selectPromotionSource
import app.n_zik.android.playback.services.sabr.DigestUse
import app.n_zik.android.playback.services.sabr.SabrDurableCapture
import app.n_zik.android.playback.services.sabr.SabrIntegrity
import app.n_zik.android.playback.services.sabr.VerifiedSabrAudio
import app.n_zik.android.playback.services.sabr.collectVerifiedSabrAudio
import app.n_zik.android.playback.services.sabr.matchesSabrDigest
import app.n_zik.android.playback.services.sabr.publishVerifiedSabr
import app.n_zik.android.playback.services.streaming.PlaybackAudioSource
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.playback.services.streaming.PlaybackRendition
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.playback.services.streaming.PlaybackTransportKind
import app.n_zik.android.playback.services.streaming.formatFromRepresentation
import app.n_zik.android.playback.services.streaming.probeCacheEntry
import app.n_zik.android.playback.services.streaming.selectCompleteStreamingPlayback
import app.n_zik.android.playback.services.streaming.storeStreamingRendition
import app.n_zik.android.playback.services.streaming.streamingRendition
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.ScopedTemporaryFiles
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.models.Format
import app.n_zik.android.playback.services.automotive.models.access.autoCached

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DurableAudioCacheTest : AudioCacheFixture() {
    @Test
    fun `verified capture publishes measured bytes and exact representation only`() {
        completeCapture().use { audio ->
            withCache { cache ->
                cache.publishVerifiedSabr(audio) {}
                assertEquals(6L, cache.completeStreamingLength(SONG_ID))
                assertEquals(audio.rendition.identity, cache.streamingRendition(SONG_ID)?.identity)
                assertEquals("HIGH", cache.streamingRendition(SONG_ID)?.quality)

                assertTrue(cache.matchesSabrDigest(SONG_ID, audio.rendition.identity))
                completeCapture(lastByte = 8).use { alternative ->
                    assertNotEquals(audio.rendition.identity, alternative.rendition.identity)
                    cache.publishVerifiedSabr(alternative) {}
                }
                assertEquals(audio.rendition.identity, cache.streamingRendition(SONG_ID)?.identity)
            }
        }
    }

    @Test
    fun `verified SABR resume checks partial cache bytes before appending`() {
        completeCapture().use { audio ->
            withCache { cache ->
                writeCacheSpan(cache, SONG_ID, byteArrayOf(1, 2, 3))
                val saved = checkNotNull(cache.getCachedSpans(SONG_ID).single().file)
                audio.verifySavedRanges(cache, SONG_ID) {}
                assertArrayEquals(byteArrayOf(1, 2, 3), saved.readBytes())
                saved.writeBytes(byteArrayOf(1, 9, 3))
                assertThrows(DownloadRepresentationMismatch::class.java) {
                    audio.verifySavedRanges(cache, SONG_ID) {}
                }
            }
        }
    }

    @Test
    fun `verified capture replaces an idle partial rendition and persists its exact bytes after reopening`() {
        completeCapture().use { audio ->
            withCache { cache ->
                val partial = byteArrayOf(9, 8)
                writeCacheSpan(cache, SONG_ID, partial)
                val identity = "140|audio/mp4|5|444"
                val previous = PlaybackRendition(identity, "LOW", checkNotNull(formatFromRepresentation(SONG_ID, identity)))
                cache.storeStreamingRendition(SONG_ID, previous)
                val metadata = ContentMetadataMutations()
                ContentMetadataMutations.setContentLength(metadata, 5L)
                cache.applyContentMetadataMutations(SONG_ID, metadata)

                StreamingCacheReaders.acquire(cache, SONG_ID).use {
                    cache.publishVerifiedSabr(audio) {}
                    assertArrayEquals(partial, checkNotNull(cache.getCachedSpans(SONG_ID).single().file).readBytes())
                }
                var checks = 0
                assertThrows(InterruptedIOException::class.java) {
                    cache.publishVerifiedSabr(audio, checkActive = {
                        assertEquals(identity, cache.streamingRendition(SONG_ID)?.identity)
                        assertArrayEquals(partial, checkNotNull(cache.getCachedSpans(SONG_ID).single().file).readBytes())
                    }) {
                        if (++checks > 1) throw InterruptedIOException("Profile changed")
                    }
                }
                assertEquals(identity, cache.streamingRendition(SONG_ID)?.identity)
                assertArrayEquals(partial, checkNotNull(cache.getCachedSpans(SONG_ID).single().file).readBytes())
                cache.publishVerifiedSabr(audio) {}
            }
            withCache { cache ->
                assertEquals(audio.length, cache.completeStreamingLength(SONG_ID))
                assertEquals(audio.rendition.identity, cache.streamingRendition(SONG_ID)?.identity)
                val payload = checkNotNull(cache.getCachedSpans(SONG_ID).single().file)
                assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), payload.readBytes())
                assertTrue(cache.matchesSabrDigest(SONG_ID))
                assertEquals(setOf(SONG_ID), cache.keys)
            }
        }
    }

    @Test
    fun `verified capture preserves complete progressive and legacy entries`() {
        val original = byteArrayOf(9, 8, 7)
        completeCapture().use { audio ->
            withCache { cache ->
                for (withRendition in listOf(true, false)) {
                    writeCacheSpan(cache, SONG_ID, original)
                    val metadata = ContentMetadataMutations()
                    ContentMetadataMutations.setContentLength(metadata, original.size.toLong())
                    cache.applyContentMetadataMutations(SONG_ID, metadata)
                    val identity = "140|audio/mp4|3|444"
                    if (withRendition) {
                        cache.storeStreamingRendition(
                            SONG_ID, PlaybackRendition(identity, "LOW", checkNotNull(formatFromRepresentation(SONG_ID, identity)),
                        ))
                    }
                    cache.publishVerifiedSabr(audio) {}
                    assertTrue(cache.hasCompleteStreamingEntry(SONG_ID))
                    assertTrue(probeCacheEntry(cache, SONG_ID) {
                        cache.verifiedCompleteStreamingLength(SONG_ID, cache.streamingRendition(SONG_ID))
                    })
                    assertFalse(StreamingCacheReaders.isReading(cache, SONG_ID))
                    assertEquals(identity.takeIf { withRendition }, cache.streamingRendition(SONG_ID)?.identity)
                    assertArrayEquals(original, checkNotNull(cache.getCachedSpans(SONG_ID).single().file).readBytes())
                    cache.removeResource(SONG_ID)
                }
            }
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
    fun `a probe pays for only one unchanged open and replacement requires another digest`() {
        completeCapture().use { audio ->
            withCache { cache ->
                cache.publishVerifiedSabr(audio) {}
                var reads = 0
                fun verify(use: DigestUse) = SabrIntegrity.verify(cache, SONG_ID, audio.rendition.identity, use) {
                    reads++
                    true
                }
                assertTrue(verify(DigestUse.Probe))
                assertTrue(verify(DigestUse.Open))
                assertEquals(1, reads)
                assertTrue(verify(DigestUse.Open))
                assertEquals(2, reads)
                assertTrue(verify(DigestUse.Probe))
                cache.removeResource(SONG_ID)
                cache.publishVerifiedSabr(audio) {}
                assertTrue(verify(DigestUse.Open))
                assertEquals(4, reads)
            }
        }
    }

    @Test
    fun `cold auto cache verifies before returning and notices restored timestamps and repair`() = runBlocking<Unit> {
        completeCapture().use { audio ->
            withCache { cache -> cache.publishVerifiedSabr(audio) {} }
            withCache { cache ->
                val file = checkNotNull(cache.getCachedSpans(SONG_ID).single().file)
                val bytes = file.readBytes()
                val time = file.lastModified()
                assertTrue(file.setLastModified(time))
                assertTrue(cache.autoCached(SONG_ID))
                assertTrue(cache.matchesSabrDigest(SONG_ID, audio.rendition.identity, DigestUse.Probe))
                file.writeBytes(ByteArray(bytes.size))
                assertTrue(file.setLastModified(time))
                assertFalse(cache.matchesSabrDigest(SONG_ID, audio.rendition.identity, DigestUse.Open))
                assertFalse(cache.autoCached(SONG_ID))
                file.writeBytes(bytes)
                assertTrue(file.setLastModified(time))
                assertTrue(cache.autoCached(SONG_ID))
            }
        }
    }

    @Test
    fun `reopening preserves a SABR digest and rejects a same length mutation`() {
        completeCapture().use { audio ->
            withCache { cache -> cache.publishVerifiedSabr(audio) {} }
            withCache { cache ->
                val rendition = checkNotNull(cache.streamingRendition(SONG_ID))
                assertEquals(123456L, rendition.format.lastModified)
                assertTrue(cache.matchesSabrDigest(SONG_ID, rendition.identity))
                assertEquals(6L, cache.verifiedCompleteStreamingLength(SONG_ID, rendition))
                checkNotNull(cache.getCachedSpans(SONG_ID).single().file).writeBytes(ByteArray(audio.length.toInt()))
                assertFalse(cache.matchesSabrDigest(SONG_ID, rendition.identity))
                assertNull(cache.verifiedCompleteStreamingLength(SONG_ID, rendition))
                assertFalse(cache.hasCompleteStreamingEntry(SONG_ID))
                assertNull(selectPromotionSource(cache, SONG_ID, "HIGH", onOpened = {}) { true })

                cache.publishVerifiedSabr(audio) {}
                assertTrue(cache.hasCompleteStreamingEntry(SONG_ID))
                assertTrue(cache.matchesSabrDigest(SONG_ID, rendition.identity))
            }
        }
    }

    // Robolectric waits for real cache revisions on the data dispatcher.
    @Test
    fun `rejection updates membership before the last reader releases the corrupt audio`() = runBlocking {
        val changes = StreamingCacheChanges()
        withCache(changes.evictor(NoOpCacheEvictor())) { cache ->
            completeCapture().use { audio -> cache.publishVerifiedSabr(audio) {} }
            changes.observe(cache, this)
            try {
                val revisions = changes.state.filterNotNull()
                val initial = withTimeout(5_000) { revisions.first() }
                StreamingCacheReaders.acquire(cache, SONG_ID).use {
                    val file = checkNotNull(cache.getCachedSpans(SONG_ID).single().file)
                    val changed = file.lastModified() + 2_000L
                    file.writeBytes(file.readBytes().also { it[1] = 9 })
                    assertTrue(file.setLastModified(changed))
                    assertTrue(cache.hasCompleteStreamingEntry(SONG_ID))
                    assertFalse(cache.hasAvailableStreamingEntry(SONG_ID))
                    assertNull(selectCompleteStreamingPlayback(
                        cache, DataSpec.Builder().setUri("https://example.test/unused").build(),
                        SONG_ID, null, PlaybackAudioSource.Quality(AudioQualityFormat.High, false),
                        "HIGH", false, DataSource.Factory { error("Corrupt audio selected") },
                    ))
                    val rejected = withTimeout(5_000) { revisions.first { it.revision > initial.revision } }
                    assertEquals(initial.bytes, rejected.bytes)
                    assertFalse(cache.hasCompleteStreamingEntry(SONG_ID))
                    assertTrue(file.exists())
                }
                withTimeout(5_000) { revisions.first { it.bytes == 0L } }
                assertTrue(cache.getCachedSpans(SONG_ID).isEmpty())
            } finally {
                synchronized(cache) { changes.close() }
            }
        }
    }

    @Test
    fun `stale rejection cannot invalidate replacement spans of the same representation`() {
        completeCapture().use { audio ->
            withCache { cache ->
                cache.publishVerifiedSabr(audio) {}
                val original = StreamingCacheChanges.originalSpans(cache, SONG_ID)
                checkNotNull(original.single().file).writeBytes(ByteArray(6))
                assertFalse(cache.matchesSabrDigest(SONG_ID, audio.rendition.identity))
                cache.removeResource(SONG_ID)
                cache.publishVerifiedSabr(audio) {}
                StreamingCacheChanges.reject(cache, SONG_ID, audio.rendition.identity, original)
                assertTrue(cache.hasCompleteStreamingEntry(SONG_ID))
                assertEquals(6L, cache.verifiedCompleteStreamingLength(SONG_ID, audio.rendition))
            }
        }
    }

    @Test
    fun `SABR verification preserves the interrupted status and the completed bytes`() {
        completeCapture().use { audio ->
            withCache { cache ->
                cache.publishVerifiedSabr(audio) {}
                Thread.currentThread().interrupt()
                try {
                    assertThrows(InterruptedIOException::class.java) {
                        cache.verifiedCompleteStreamingLength(SONG_ID, audio.rendition)
                    }
                    assertTrue(cache.hasCompleteStreamingEntry(SONG_ID))
                    assertTrue(Thread.currentThread().isInterrupted)
                } finally {
                    Thread.interrupted()
                }
                assertTrue(cache.matchesSabrDigest(SONG_ID, audio.rendition.identity))
            }
        }
    }

    @Test
    fun `incomplete or interrupted capture cannot publish bytes`() {
        capture().use { capture ->
            assertThrows(EOFException::class.java) { capture.finish {} }
            assertThrows(IOException::class.java) {
                capture.append(SabrChunk(byteArrayOf(1), 2L, false, 1, 0L, 10_000L))
            }
        }

        withCache(LeastRecentlyUsedCacheEvictor(6L)) { cache ->
            writeCacheSpan(cache, "existing", ByteArray(6))
            var checks = 0
            assertThrows(InterruptedIOException::class.java) {
                completeCapture().use { audio ->
                    cache.publishVerifiedSabr(audio) {
                        if (++checks > 1) throw InterruptedIOException("Profile changed")
                    }
                }
            }
            assertEquals(6L, cache.cacheSpace)
            assertEquals(6L, cache.getCachedSpans("existing").single().length)
            assertNull(cache.completeStreamingLength(SONG_ID))
            assertNull(cache.streamingRendition(SONG_ID))
        }
    }

    @Test
    fun `large and unknown length captures record the measured length and serve exact file ranges`() {
        val chunkSize = 6 * 1024 * 1024
        val length = 1L + chunkSize * 3L
        for (advertised in listOf(length, null)) {
            val stage = folder.newFolder()
            capture(advertised, length, stage).use { capture ->
                capture.append(SabrChunk(byteArrayOf(1), 0L, true, null, null, null))
                for (index in 0..2) {
                    capture.append(SabrChunk(
                        ByteArray(chunkSize) { (index + 2).toByte() },
                        1L + chunkSize * index.toLong(), false, index + 1, index * 3_400L, 3_400L,
                    ))
                }
                capture.finish { assertEquals(length, it.length()) }.use { audio ->
                    assertEquals(length, audio.rendition.format.contentLength)
                    val request = DataSpec.Builder().setUri("https://example.test/unused")
                        .setPosition(length - 2).setLength(2).setKey(SONG_ID).build()
                    val source = audio.dataSource()
                    try {
                        assertEquals(2L, source.open(request))
                        assertEquals(request.uri, source.uri)
                        val read = ByteArray(2)
                        assertEquals(2, source.read(read, 0, read.size))
                        assertArrayEquals(byteArrayOf(4, 4), read)
                    } finally {
                        source.close()
                    }
                    assertTrue(stage.listFiles().orEmpty().isEmpty())
                }
            }
        }
    }

    @Test
    fun `unknown length cannot publish a valid container prefix ending before the advertised duration`() {
        val stage = folder.newFolder()
        capture(null, 6L, stage).use { capture ->
            capture.append(SabrChunk(byteArrayOf(1, 2), 0L, true, null, null, null))
            capture.append(SabrChunk(byteArrayOf(3, 4), 2L, false, 1, 0L, 8_000L))
            assertThrows(EOFException::class.java) {
                capture.finish { error("Incomplete media must not reach container validation") }
            }
        }
        assertTrue(stage.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `unknown length obeys the cap and rejects a mismatched overlap`() {
        val stage = folder.newFolder()
        capture(null, 4L, stage).use { capture ->
            capture.append(SabrChunk(byteArrayOf(1, 2), 0L, true, null, null, null))
            assertThrows(IOException::class.java) {
                capture.append(SabrChunk(byteArrayOf(3, 4, 5), 2L, false, 1, 0L, 10_000L))
            }
            assertThrows(IOException::class.java) {
                capture.append(SabrChunk(byteArrayOf(9, 3), 1L, false, 1, 0L, 10_000L))
            }
        }
        assertTrue(stage.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `startup cleanup removes abandoned files and retains an active stage`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = ScopedTemporaryFiles.sabrDirectory(context, ProfileStorageIdentity("stage-test", "1"))
        ScopedTemporaryFiles.createSabrStage(directory).use { stage ->
            val abandoned = directory.resolve("capture_5.part").apply { writeBytes(byteArrayOf(1)) }
            ScopedTemporaryFiles.cleanAbandonedSabrStages(context)
            assertFalse(abandoned.exists())
            assertTrue(stage.file.exists())
        }
    }

    @Test
    fun `a stalled producer removes its staged bytes`() = runTest {
        val stage = folder.newFolder()
        val result = runCatching {
            collectVerifiedSabrAudio(
                flow {
                    emit(SabrChunk(byteArrayOf(1, 2), 0L, true, null, null, null))
                    awaitCancellation()
                },
                capture(null, 4L, stage),
                checkCurrent = {},
                progressTimeoutMs = 100L,
            )
        }
        assertTrue(result.exceptionOrNull() is IOException)
        assertTrue(stage.listFiles().orEmpty().isEmpty())
    }

    private fun capture(
        length: Long? = 6L,
        maxBytes: Long = 6L,
        directory: File = folder.newFolder(),
    ): SabrDurableCapture {
        val bootstrap = mockk<SabrBootstrap> {
            every { videoId } returns SONG_ID
            every { audioFormat } returns SabrFormatId(251, 123456L, "")
            every { mimeType } returns "audio/webm"
            every { contentLengthBytes } returns length
            every { durationMs } returns 10_000L
        }
        return checkNotNull(SabrDurableCapture.create(
            directory, Format(SONG_ID, itag = 251, mimeType = "audio/webm"), bootstrap, "HIGH", maxBytes,
        ))
    }

    private fun completeCapture(lastByte: Byte = 6): VerifiedSabrAudio {
        return capture().use { capture ->
            capture.append(SabrChunk(byteArrayOf(1, 2), 0L, true, null, null, null))
            capture.append(SabrChunk(byteArrayOf(3, 4), 2L, false, 1, 0L, 5_000L))
            capture.append(SabrChunk(byteArrayOf(5, lastByte), 4L, false, 2, 5_000L, 5_000L))
            capture.finish { assertEquals(6L, it.length()) }
        }
    }
}
