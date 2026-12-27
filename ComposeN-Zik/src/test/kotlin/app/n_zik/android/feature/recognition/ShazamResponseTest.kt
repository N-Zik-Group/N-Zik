package app.n_zik.android.feature.recognition

import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShazamResponseTest {
    private val repository = ShazamRepository()

    private fun read(code: Int, proxy: Boolean, text: String): RecognizedTrack? {
        var closed = false
        val stream = object : ForwardingSource(Buffer().writeUtf8(text)) {
            override fun close() {
                closed = true
                super.close()
            }
        }.buffer()
        val body = object : ResponseBody() {
            override fun source() = stream
            override fun contentType(): MediaType? = null
            override fun contentLength() = -1L
        }
        val response = Response.Builder()
            .request(Request.Builder().url("https://example.invalid/").build())
            .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body).build()
        return repository.readRecognitionResponse(response, proxy).also {
            assertTrue("Response was left open for $code (proxy=$proxy)", closed)
        }
    }

    @Test
    fun errorsCloseTheBodyBeforeFallback() {
        assertNull(read(429, true, "rate limited"))
        assertNull(read(502, true, "proxy down"))
        assertNull(read(403, false, "denied"))
    }

    @Test
    fun parsingAlwaysClosesTheBody() {
        assertNull(read(200, true, "invalid"))
        val track = read(200, false, """{"track":{"title":"Demo","subtitle":"Artist"}}""")
        assertEquals(RecognizedTrack("Demo", "Artist"), track)
    }
}
