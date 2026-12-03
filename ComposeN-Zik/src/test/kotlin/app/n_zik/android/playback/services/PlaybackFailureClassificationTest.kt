package app.n_zik.android.playback.services

import java.io.IOException
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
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

    private fun playbackError(
        code: Int = PlaybackException.ERROR_CODE_UNSPECIFIED,
        cause: Throwable? = null,
    ) = PlaybackException("Playback failed", cause, code)

    private fun httpResponse(code: Int) = HttpDataSource.InvalidResponseCodeException(
        code, null, null, emptyMap(), mockk<DataSpec>(relaxed = true), ByteArray(0)
    )
}
