package app.n_zik.android.playback.services.sabr

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceException
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrFailureKind
import com.metrolist.innertubex.sabr.SabrProtocolException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import app.n_zik.android.playback.services.engine.isDnsFailure
import app.n_zik.android.playback.services.engine.isPlaybackRepresentationChange
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.request
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.source

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
internal object SabrSourceFailureCases {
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
}
