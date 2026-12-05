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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SabrPlaybackDataSourceTest {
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
    fun `tokenless renewal repeats verified bytes and refuses a different representation or boundary`() {
        val original = renewalBootstrap()
        val initial = SabrStreamAttempt(original, {
            flowOf(
                chunk(0, "a", initialization = true),
                chunk(1, "bc", 0).copy(durationMs = 5_000L),
                chunk(3, "de", 5_000).copy(durationMs = 5_000L),
            )
        })
        data class Candidate(val bootstrap: SabrBootstrap, val repeated: String, val expected: String?)
        val cases = listOf(
            Candidate(renewalBootstrap(), "bc", "abcde"),
            Candidate(renewalBootstrap(lastModified = 124L), "xx", "abcde"),
            Candidate(renewalBootstrap(), "xx", null),
        )
        for (case in cases) {
            var attempts = 0
            val source = SabrPlaybackDataSource(5L, { startMs ->
                initial.chunksWithRenewal(startMs, renewalAfterMs = 5_000L, renew = {
                    attempts++
                    SabrStreamAttempt(case.bootstrap, {
                        flowOf(chunk(0, "a", initialization = true), chunk(1, case.repeated, 0), chunk(3, "de", 5_000))
                    })
                })
            }, durationMs = 10_000L)
            try {
                source.open(request())
                if (case.expected == null) {
                    assertThrows(IOException::class.java) { readAll(source) }
                } else {
                    assertArrayEquals(case.expected.encodeToByteArray(), readAll(source))
                }
                assertEquals(1, attempts)
            } finally {
                source.close()
            }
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
