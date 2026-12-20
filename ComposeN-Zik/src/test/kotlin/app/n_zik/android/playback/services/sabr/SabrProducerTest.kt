package app.n_zik.android.playback.services.sabr

import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.playback.services.engine.isPlaybackCancellation
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.chunk
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.readAll
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.request
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.source

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SabrProducerTest {
    @Test
    fun `producer preserves the exact attestation rejection callback`() {
        val rejection = SabrAttestationRejectedException {}
        assertSame(rejection, SabrPlaybackDataSource.producerFailure(rejection))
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
    fun `stalled producers become bounded IO timeouts`() = SabrSourceFailureCases.`stalled producers become bounded IO timeouts`()

    @Test
    fun `wrapped DNS failures retain offline classification without endpoint details`() = SabrSourceFailureCases.`wrapped DNS failures retain offline classification without endpoint details`()

    @Test
    fun `SABR HTTP 404 requests a fresh bootstrap without provider details`() = SabrSourceFailureCases.`SABR HTTP 404 requests a fresh bootstrap without provider details`()

    @Test
    fun `typed attestation rejection remains distinct from ordinary reload`() = SabrSourceFailureCases.`typed attestation rejection remains distinct from ordinary reload`()
}
