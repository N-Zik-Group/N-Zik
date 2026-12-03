package app.n_zik.android.playback.services

import java.io.IOException
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.metrolist.innertubex.InnerTubeHttpException
import io.ktor.http.HttpStatusCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackFailureClassificationTest {
    @Test
    fun `expired URLs and invalid ranges take distinct recovery paths`() {
        listOf(401, 403, 410).forEach { code ->
            val error = playbackError(cause = IllegalStateException("Loader", httpResponse(code)))
            assertEquals(code, getHttpResponseCode(error))
            assertTrue(isExpiredUrlError(error))
            assertFalse(isRangeNotSatisfiableError(error))
        }

        val rangeError = playbackError(cause = httpResponse(416))
        assertTrue(isRangeNotSatisfiableError(rangeError))
        assertFalse(isExpiredUrlError(rangeError))
        assertFalse(isExpiredUrlError(playbackError(cause = httpResponse(404))))
    }

    @Test
    fun `page reload reads up to two nested messages`() {
        val reload = IllegalStateException("La pagina deve essere RICARICATA")
        val nested = IllegalStateException("Loader", reload)
        assertTrue(isPageReloadError(playbackError(cause = nested)))
        assertFalse(isPageReloadError(playbackError(cause = IllegalStateException("Wrapper", nested))))
    }

    @Test
    fun `renderer errors accept the immediate PlaybackException cause`() {
        val rendererError = playbackError(code = PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED)
        assertTrue(isAudioRendererError(rendererError))
        assertTrue(isAudioRendererError(playbackError(cause = rendererError)))
        assertFalse(isAudioRendererError(playbackError(cause = IllegalStateException("Loader", rendererError))))
        assertTrue(isRemotePlaybackError(playbackError(code = PlaybackException.ERROR_CODE_REMOTE_ERROR)))
        assertTrue(isFileNotFoundError(playbackError(code = PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)))
    }

    @Test
    fun `stream resolution preserves typed forbidden and gone responses`() {
        for (status in listOf(HttpStatusCode.Forbidden, HttpStatusCode.Gone)) {
            val requestError = InnerTubeHttpException("player:WEB_REMIX", status)
            val error = toStreamResolutionPlaybackException("testVideoId", requestError)
            assertEquals(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, error.errorCode)
            assertSame(requestError, error.cause)
            assertNull(getHttpResponseCode(error))
        }
    }

    @Test
    fun `resolver authentication and range responses stay off the CDN recovery paths`() {
        for (status in listOf(HttpStatusCode.Unauthorized, HttpStatusCode.RequestedRangeNotSatisfiable)) {
            val requestError = InnerTubeHttpException("player:WEB_REMIX", status)
            val error = toStreamResolutionPlaybackException("testVideoId", requestError)
            assertEquals(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, error.errorCode)
            assertSame(requestError, error.cause)
            assertFalse(isExpiredUrlError(error))
            assertFalse(isRangeNotSatisfiableError(error))
        }
    }

    @Test
    fun `untyped errors keep IO and unplayable handling without interpreting HTTP from text`() {
        val scenarios = listOf(
            IllegalStateException("Request 403 was queued") to PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            IOException("Connection failed (403)") to PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            IllegalStateException("This track is unplayable") to PlaybackException.ERROR_CODE_REMOTE_ERROR,
        )
        for ((requestError, expectedCode) in scenarios) {
            val error = toStreamResolutionPlaybackException("testVideoId", requestError)
            assertEquals(expectedCode, error.errorCode)
            assertSame(requestError, error.cause)
        }
    }

    @Test
    fun `load policy hands CDN range failures to player recovery`() {
        val exception = IOException("Loader", httpResponse(416))

        assertEquals(C.TIME_UNSET, loadRetryDelay(exception))
    }

    @Test
    fun `a changed representation is reopened by player recovery instead of retried on the old loader`() {
        assertEquals(C.TIME_UNSET, loadRetryDelay(PlaybackRepresentationChangedException()))
    }

    @Test
    fun `wrapped resolution network failure can use complete cache but interruption cannot`() {
        val unreachable = toStreamResolutionPlaybackException("testVideoId", IOException("Connection failed"))
        assertTrue(canFallBackToCompleteStream(unreachable))
        assertFalse(canFallBackToCompleteStream(IOException("Cancelled", InterruptedException())))
        assertFalse(canFallBackToCompleteStream(playbackError(PlaybackException.ERROR_CODE_REMOTE_ERROR)))
    }

    @Test
    fun `load policy keeps normal retry delay for resolver range failures`() {
        val requestError = InnerTubeHttpException("player:WEB_REMIX", HttpStatusCode.RequestedRangeNotSatisfiable)
        val exception = IOException("Loader", toStreamResolutionPlaybackException("testVideoId", requestError))

        assertEquals(2_000L, loadRetryDelay(exception))
    }

    private fun loadRetryDelay(error: IOException): Long {
        val dataSpec = DataSpec.Builder().setUri("https://example.com/audio").build()
        val loadError = LoadErrorHandlingPolicy.LoadErrorInfo(
            LoadEventInfo(1L, dataSpec, 0L),
            MediaLoadData(C.DATA_TYPE_MEDIA),
            error,
            1,
        )
        return PlaybackLoadErrorPolicy(
            onRetryCount = {},
            onRetryExhausted = { throw AssertionError("This failure should not exhaust the retry budget") },
            isNetworkAvailable = { true },
            isStaleMonitorOfflineFailure = { false },
        ).getRetryDelayMsFor(loadError)
    }

    private fun playbackError(
        code: Int = PlaybackException.ERROR_CODE_UNSPECIFIED,
        cause: Throwable? = null,
    ) = PlaybackException("Playback failed", cause, code)

    private fun httpResponse(code: Int) = HttpDataSource.InvalidResponseCodeException(
        code, null, null, emptyMap(), mockk<DataSpec>(relaxed = true), ByteArray(0)
    )
}
