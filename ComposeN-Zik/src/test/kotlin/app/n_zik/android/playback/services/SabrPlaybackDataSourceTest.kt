package app.n_zik.android.playback.services

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import com.metrolist.innertubex.sabr.SabrFailureKind
import com.metrolist.innertubex.sabr.SabrFormatId
import com.metrolist.innertubex.sabr.SabrProtocolException
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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
class SabrPlaybackDataSourceTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `overlapping chunks deliver only the original bytes until exact EOF`() {
        val source = source(
            9L,
            chunk(0, "abc", initialization = true),
            chunk(2, "cdef"),
            chunk(0, "abc", initialization = true),
            chunk(5, "fghi"),
        )
        try {
            assertEquals(9L, source.open(request()))
            assertArrayEquals("abcdefghi".encodeToByteArray(), readAll(source))
            assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(1), 0, 1))
            source.close()
            assertEquals(0L, source.open(request(position = 9)))
            assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(1), 0, 1))
            source.close()
            val error = assertThrows(DataSourceException::class.java) { source.open(request(position = 10)) }
            assertTrue(DataSourceException.isCausedByPositionOutOfRange(error))
        } finally {
            source.close()
        }
    }

    @Test
    fun `seek reopens at a verified byte range and respects the requested length`() {
        val requests = mutableListOf<Long>()
        val source = SabrPlaybackDataSource(10L, { startMs ->
            requests.add(startMs)
            if (startMs == 0L) {
                flowOf(chunk(0, "abc", initialization = true), chunk(3, "def", 2_500), chunk(6, "ghij", 4_000))
            } else {
                flowOf(chunk(0, "abc", initialization = true), chunk(6, "ghij", 4_000))
            }
        }, durationMs = 5_000L)
        try {
            source.open(request())
            assertArrayEquals("abcdefghij".encodeToByteArray(), readAll(source))
            source.close()
            assertEquals(2L, source.open(request(position = 7, length = 2)))
            assertArrayEquals("hi".encodeToByteArray(), readAll(source))
            assertEquals(listOf(0L, 3_000L), requests)
        } finally {
            source.close()
        }
    }

    @Test
    fun `seek restarts from zero when the hinted stream skips the requested byte`() {
        val requests = mutableListOf<Long>()
        val source = SabrPlaybackDataSource(10L, { startMs ->
            requests.add(startMs)
            if (startMs == 0L) {
                flowOf(chunk(0, "abcd", 2_000), chunk(4, "efghij", 4_000))
            } else {
                flowOf(chunk(6, "ghij", 4_500))
            }
        }, durationMs = 5_000L)
        try {
            source.open(request())
            assertArrayEquals("abcdefghij".encodeToByteArray(), readAll(source))
            source.close()
            source.open(request(position = 5))
            assertArrayEquals("fghij".encodeToByteArray(), readAll(source))
            assertEquals(listOf(0L, 3_000L, 0L), requests)
        } finally {
            source.close()
        }
    }

    @Test
    fun `indexed seek opens an unread byte from its exact media time`() {
        val requests = mutableListOf<Long>()
        val source = SabrPlaybackDataSource(10L, { startMs ->
            requests += startMs
            flowOf(chunk(0, "abc", initialization = true), chunk(6, "ghij", 40_000L))
        }, durationMs = 45_000L, seekTimeMs = { position -> 40_000L.takeIf { position == 7L } })
        try {
            assertEquals(2L, source.open(request(position = 7L, length = 2L)))
            assertArrayEquals("hi".encodeToByteArray(), readAll(source))
            assertEquals(listOf(39_000L), requests)
        } finally {
            source.close()
        }
    }

    @Test
    fun `an unverified replacement leaves the original audio intact`() = runTest {
        val bootstrap = renewalBootstrap()
        val initialization = chunk(0, "a", initialization = true)
        val firstMedia = chunk(1, "b", 0).copy(sequenceNumber = 1, durationMs = 1_000L)
        val original = SabrStreamAttempt(bootstrap, {
            flow {
                emit(initialization)
                emit(firstMedia)
                delay(50L)
                emit(chunk(2, "cde", 1_000).copy(sequenceNumber = 2, durationMs = 9_000L))
            }
        })
        val extension = chunk(2, "XYz", 1_000).copy(sequenceNumber = 2, durationMs = 9_000L)
        val candidates = listOf(
            SabrStreamAttempt(renewalBootstrap(lastModified = 124L), { flowOf(firstMedia, extension) }),
            SabrStreamAttempt(bootstrap, {
                flowOf(chunk(0, "x", initialization = true), firstMedia, extension)
            }),
            SabrStreamAttempt(bootstrap, { flowOf(chunk(-1, "xb", 0), firstMedia, extension) }),
            SabrStreamAttempt(bootstrap, { flowOf(firstMedia.copy(data = "x".encodeToByteArray()), extension) }),
            SabrStreamAttempt(bootstrap, { flowOf(extension) }),
            SabrStreamAttempt(bootstrap, { flowOf(initialization, firstMedia) }),
            SabrStreamAttempt(bootstrap, { flowOf(firstMedia, extension.copy(sequenceNumber = 3)) }),
            SabrStreamAttempt(bootstrap, {
                flow {
                    emit(firstMedia)
                    throw IOException("Replacement request failed after resolution")
                }
            }),
        )
        for (replacement in candidates) {
            var attempts = 0
            val result = original.chunksWithRenewal(0L, renewalAfterMs = 1_000L, renew = {
                attempts++
                replacement
            }).toList()
            assertEquals("abcde", result.joinToString("") { it.data.decodeToString() })
            assertEquals(1, attempts)
        }
    }

    @Test
    fun `a verified replacement crosses the advancing boundary and preserves durable capture`() = runTest {
        val bootstrap = renewalBootstrap()
        val candidateReading = CompletableDeferred<Unit>()
        val allowCandidate = CompletableDeferred<Unit>()
        val originalCancelled = CompletableDeferred<Unit>()
        var renewedFrom: Long? = null
        val published = mutableListOf<SabrChunk>()
        val initialization = chunk(0, "a", initialization = true)
        val first = chunk(1, "b", 1_000).copy(sequenceNumber = 1, durationMs = 1_000L)
        val pending = chunk(2, "c", 2_000).copy(sequenceNumber = 2, durationMs = 1_000L)
        val original = SabrStreamAttempt(bootstrap, {
            flow {
                try {
                    emit(initialization)
                    emit(first)
                    candidateReading.await()
                    emit(pending)
                    awaitCancellation()
                } finally {
                    originalCancelled.complete(Unit)
                }
            }
        })
        original.chunksWithRenewal(0L, renewalAfterMs = 1_000L, renew = {
            SabrStreamAttempt(bootstrap, { startMs ->
                renewedFrom = startMs
                flow {
                    emit(initialization)
                    emit(first)
                    candidateReading.complete(Unit)
                    allowCandidate.await()
                    emit(chunk(2, "cd", 3_000).copy(sequenceNumber = 3, durationMs = 1_000L))
                    originalCancelled.await()
                    emit(chunk(4, "e", 4_000).copy(sequenceNumber = 4, durationMs = 6_000L))
                }
            })
        }).collect { chunk ->
            published += chunk
            if (chunk === pending) {
                assertFalse(allowCandidate.isCompleted)
                assertFalse(originalCancelled.isCompleted)
                allowCandidate.complete(Unit)
            }
        }

        assertEquals(0L, renewedFrom)
        assertEquals(listOf(0L, 1L, 2L, 3L, 4L), published.map { it.startRange })
        val format = Format(bootstrap.videoId, itag = 251, mimeType = "audio/webm")
        checkNotNull(SabrDurableCapture.create(folder.newFolder(), format, bootstrap, "HIGH", 5L)).use { capture ->
            published.forEach { assertTrue(capture.append(it)) }
            capture.finish { assertArrayEquals("abcde".encodeToByteArray(), it.readBytes()) }.use { verified ->
                assertEquals(5L, verified.length)
                assertEquals("HIGH", verified.rendition.quality)
            }
        }
    }

    @Test
    fun `the renewal timeout covers resolution and waiting for replacement bytes`() = runTest {
        for (stallDuringResolution in listOf(true, false)) {
            val bootstrap = renewalBootstrap()
            val candidateWaiting = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Unit>()
            val first = chunk(1, "b", 0).copy(durationMs = 1_000L)
            val original = SabrStreamAttempt(bootstrap, {
                flow {
                    emit(chunk(0, "a", initialization = true))
                    emit(first)
                    candidateWaiting.await()
                    emit(chunk(2, "c", 1_000).copy(durationMs = 1_000L))
                    delay(50L)
                    assertTrue(cancelled.isCompleted)
                    emit(chunk(3, "de", 2_000).copy(durationMs = 8_000L))
                }
            })
            suspend fun stall(): Nothing {
                try {
                    candidateWaiting.complete(Unit)
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            }
            val result = original.chunksWithRenewal(0L, renewalAfterMs = 1_000L, renewalTimeoutMs = 20L, renew = {
                if (stallDuringResolution) stall()
                SabrStreamAttempt(bootstrap, {
                    flow {
                        emit(first)
                        stall()
                    }
                })
            }).toList()

            assertEquals("abcde", result.joinToString("") { it.data.decodeToString() })
        }
    }

    @Test
    fun `changing ownership during candidate preparation cancels both streams`() = runTest {
        val bootstrap = renewalBootstrap()
        val sessionChanged = PlaybackTransportSessionChangedException()
        val first = chunk(1, "b", 0).copy(durationMs = 1_000L)
        var current = true
        var originalCancelled = false
        var candidateCancelled = false
        val original = SabrStreamAttempt(bootstrap, {
            flow {
                try {
                    emit(chunk(0, "a", initialization = true))
                    emit(first)
                    awaitCancellation()
                } finally {
                    originalCancelled = true
                }
            }
        })
        val failure = runCatching {
            original.chunksWithRenewal(0L, renewalAfterMs = 1_000L, checkCurrent = {
                if (!current) throw sessionChanged
            }, renew = {
                SabrStreamAttempt(bootstrap, {
                    flow {
                        try {
                            emit(first)
                            current = false
                            throw sessionChanged
                        } finally {
                            candidateCancelled = true
                        }
                    }
                })
            }).toList()
        }.exceptionOrNull()

        assertTrue(generateSequence(failure) { it.cause }.take(8).any { it === sessionChanged })
        assertTrue(originalCancelled)
        assertTrue(candidateCancelled)
    }

    @Test
    fun `a failed proactive resolution keeps original audio until actual expiry`() = runTest {
        val bootstrap = renewalBootstrap()
        val expired = SabrBootstrapExpiredException()
        val original = SabrStreamAttempt(bootstrap, {
            flow {
                emit(chunk(0, "a", initialization = true))
                emit(chunk(1, "b", 0).copy(durationMs = 1_000L))
                yield()
                emit(chunk(2, "c", 1_000).copy(durationMs = 1_000L))
                throw expired
            }
        })
        val delivered = mutableListOf<SabrChunk>()
        val result = runCatching {
            original.chunksWithRenewal(0L, renewalAfterMs = 1_000L, renew = {
                throw IOException("Proactive resolution failed")
            }).toList(delivered)
        }
        assertEquals("abc", delivered.joinToString("") { it.data.decodeToString() })
        val failure = result.exceptionOrNull()
        assertTrue(failure is SabrBootstrapExpiredException)
        assertTrue(generateSequence(failure) { it.cause }.any { it === expired })
    }

    @Test
    fun `closing for a seek cancels both original and staged replacement`() {
        val started = CountDownLatch(1)
        val originalCancelled = CountDownLatch(1)
        val candidateCancelled = CountDownLatch(1)
        val bootstrap = renewalBootstrap()
        val first = chunk(1, "b", 0).copy(durationMs = 1_000L)
        val original = SabrStreamAttempt(bootstrap, {
            flow {
                try {
                    emit(chunk(0, "a", initialization = true))
                    emit(first)
                    emit(chunk(2, "c", 1_000).copy(durationMs = 1_000L))
                    awaitCancellation()
                } finally {
                    originalCancelled.countDown()
                }
            }
        })
        val source = SabrPlaybackDataSource(5L, { startMs ->
            if (startMs > 0L) {
                flowOf(chunk(4, "e", 9_000L).copy(durationMs = 1_000L))
            } else original.chunksWithRenewal(startMs, renewalAfterMs = 1_000L, renew = {
                SabrStreamAttempt(bootstrap, {
                    flow {
                        try {
                            emit(first)
                            started.countDown()
                            awaitCancellation()
                        } finally {
                            candidateCancelled.countDown()
                        }
                    }
                })
            })
        }, durationMs = 10_000L, seekTimeMs = { position -> 9_000L.takeIf { position == 4L } })
        try {
            source.open(request())
            val read = ByteArray(3)
            for (offset in read.indices) assertEquals(1, source.read(read, offset, 1))
            assertArrayEquals("abc".encodeToByteArray(), read)
            assertTrue(started.await(5L, TimeUnit.SECONDS))
            source.close()
            assertTrue(originalCancelled.await(5L, TimeUnit.SECONDS))
            assertTrue(candidateCancelled.await(5L, TimeUnit.SECONDS))
            assertEquals(1L, source.open(request(position = 4L)))
            assertArrayEquals("e".encodeToByteArray(), readAll(source))
        } finally {
            source.close()
        }
    }

    @Test
    fun `producer preserves the exact attestation rejection callback`() {
        val rejection = SabrAttestationRejectedException {}
        assertSame(rejection, SabrPlaybackDataSource.producerFailure(rejection))
    }

    private fun renewalBootstrap(lastModified: Long = 123L): SabrBootstrap = mockk {
        every { videoId } returns "abcdefghijk"
        every { audioFormat } returns SabrFormatId(251, lastModified, "")
        every { audioTrackId } returns null
        every { isDrc } returns false
        every { mimeType } returns "audio/webm"
        every { durationMs } returns 10_000L
        every { contentLengthBytes } returns 5L
        every { poToken } returns null
    }

    @Test
    fun `unknown length reaches EOF after a contiguous audio payload`() {
        val source = source(null, chunk(0, "abc", initialization = true), chunk(3, "def"))
        try {
            assertEquals(C.LENGTH_UNSET.toLong(), source.open(request()))
            assertArrayEquals("abcdef".encodeToByteArray(), readAll(source))
        } finally {
            source.close()
        }
    }

    @Test
    fun `conflicting and skipped ranges fail instead of stitching unrelated audio`() {
        listOf(chunk(2, "xdef"), chunk(4, "def"), chunk(3, "defghijk")).forEach { misaligned ->
            val source = source(9L, chunk(0, "abc"), misaligned)
            try {
                source.open(request())
                assertThrows(IOException::class.java) { readAll(source) }
            } finally {
                source.close()
            }
        }
    }

    @Test
    fun `truncated known length and initialization only streams fail rather than report EOF`() {
        val truncated = source(7L, chunk(0, "abc"))
        val initializationOnly = source(null, chunk(0, "abc", initialization = true))
        listOf(truncated, initializationOnly).forEach { source ->
            try {
                source.open(request())
                assertThrows(EOFException::class.java) { readAll(source) }
            } finally {
                source.close()
            }
        }
    }

    @Test
    fun `close wakes the blocked media loader and cancels the SABR producer`() {
        val producerWaiting = CountDownLatch(1)
        val producerCancelled = CountDownLatch(1)
        val loaderWaiting = CountDownLatch(1)
        val source = SabrPlaybackDataSource(null, {
            flow {
                try {
                    assertTrue(Thread.currentThread().name.startsWith("DefaultDispatcher-worker-"))
                    emit(chunk(0, "abc"))
                    producerWaiting.countDown()
                    awaitCancellation()
                } finally {
                    producerCancelled.countDown()
                }
            }
        }, durationMs = 0L)
        val loader = FutureTask {
            source.open(request())
            assertEquals(3, source.read(ByteArray(3), 0, 3))
            loaderWaiting.countDown()
            val error = assertThrows(InterruptedIOException::class.java) { source.read(ByteArray(1), 0, 1) }
            assertTrue(error.isPlaybackCancellation())
        }
        val worker = thread(isDaemon = true, name = "test-media-loader") { loader.run() }
        try {
            assertTrue(producerWaiting.await(5, TimeUnit.SECONDS))
            assertTrue(loaderWaiting.await(5, TimeUnit.SECONDS))
            source.close()
            loader.get(5, TimeUnit.SECONDS)
            assertTrue(producerCancelled.await(5, TimeUnit.SECONDS))
        } finally {
            source.close()
            worker.join(5_000L)
        }
    }

    @Test
    fun `stalled producers become bounded IO timeouts`() {
        val source = SabrPlaybackDataSource(null, { flow { awaitCancellation() } }, durationMs = 0L, readTimeoutMs = 250L)
        try {
            val error = assertThrows(DataSourceException::class.java) { source.open(request()) }
            assertEquals(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, error.reason)
            assertTrue(error.cause is SocketTimeoutException)
        } finally {
            source.close()
        }
    }

    @Test
    fun `wrapped DNS failures retain offline classification without endpoint details`() {
        val source = SabrPlaybackDataSource(null, {
            flow { throw IllegalStateException("endpoint detail", UnknownHostException("host detail")) }
        }, durationMs = 0L)
        try {
            val error = assertThrows(UnknownHostException::class.java) { source.open(request()) }
            assertTrue(isDnsFailure(error))
            generateSequence<Throwable>(error) { it.cause }.take(8).forEach {
                assertTrue(it is UnknownHostException)
                assertEquals("SABR audio DNS lookup failed", it.message)
            }
        } finally {
            source.close()
        }
    }

    @Test
    fun `SABR HTTP 404 requests a fresh bootstrap without provider details`() {
        val source = SabrPlaybackDataSource(null, {
            flow { throw SabrProtocolException("provider detail", httpStatusCode = 404) }
        }, durationMs = 0L)
        try {
            val error = assertThrows(SabrBootstrapExpiredException::class.java) { source.open(request()) }
            assertTrue(error.isPlaybackRepresentationChange())
            generateSequence<Throwable>(error) { it.cause }.take(8).forEach {
                assertTrue(it is SabrBootstrapExpiredException)
                assertEquals("SABR playback requires a new bootstrap", it.message)
            }
        } finally {
            source.close()
        }
    }

    @Test
    fun `typed attestation rejection remains distinct from ordinary reload`() {
        val reload = SabrPlaybackDataSource.producerFailure(
            SabrProtocolException("provider detail", kind = SabrFailureKind.RELOAD_PLAYER),
        )
        val attestation = SabrPlaybackDataSource.producerFailure(
            SabrProtocolException("provider detail", kind = SabrFailureKind.ATTESTATION_REQUIRED),
        )

        assertEquals(SabrBootstrapExpiredException::class.java, reload.javaClass)
        assertEquals(SabrAttestationRejectedException::class.java, attestation.javaClass)
        assertTrue(attestation.isPlaybackRepresentationChange())
        assertEquals(null, attestation.cause)
    }

    private fun source(length: Long?, vararg chunks: SabrChunk): SabrPlaybackDataSource =
        SabrPlaybackDataSource(length, { flowOf(*chunks) }, durationMs = 0L)

    private fun chunk(start: Long, bytes: String, startMs: Long? = null, initialization: Boolean = false): SabrChunk =
        SabrChunk(bytes.encodeToByteArray(), start, initialization, null, startMs, null)

    private fun request(position: Long = 0L, length: Long = C.LENGTH_UNSET.toLong()): DataSpec =
        DataSpec.Builder()
            .setUri(Uri.parse("nzik-audio:track"))
            .setPosition(position)
            .setLength(length)
            .build()

    private fun readAll(source: SabrPlaybackDataSource): ByteArray {
        val data = ByteArrayOutputStream()
        val buffer = ByteArray(3)
        while (true) {
            val count = source.read(buffer, 0, buffer.size)
            if (count == C.RESULT_END_OF_INPUT) return data.toByteArray()
            data.write(buffer, 0, count)
        }
    }
}
