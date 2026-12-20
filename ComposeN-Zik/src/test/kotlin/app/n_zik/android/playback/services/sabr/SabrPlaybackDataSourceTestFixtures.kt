package app.n_zik.android.playback.services.sabr

import java.io.ByteArrayOutputStream
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import com.metrolist.innertubex.sabr.SabrFormatId
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
internal object SabrPlaybackDataSourceTestFixtures {
    fun renewalBootstrap(lastModified: Long = 123L): SabrBootstrap = mockk {
        every { videoId } returns "abcdefghijk"
        every { audioFormat } returns SabrFormatId(251, lastModified, "")
        every { audioTrackId } returns null
        every { isDrc } returns false
        every { mimeType } returns "audio/webm"
        every { durationMs } returns 10_000L
        every { contentLengthBytes } returns 5L
        every { poToken } returns null
    }

    fun source(length: Long?, vararg chunks: SabrChunk): SabrPlaybackDataSource =
        SabrPlaybackDataSource(length, { flowOf(*chunks) }, durationMs = 0L)

    fun chunk(start: Long, bytes: String, startMs: Long? = null, initialization: Boolean = false): SabrChunk =
        SabrChunk(bytes.encodeToByteArray(), start, initialization, null, startMs, null)

    fun request(position: Long = 0L, length: Long = C.LENGTH_UNSET.toLong()): DataSpec =
        DataSpec.Builder()
            .setUri(Uri.parse("nzik-audio:track"))
            .setPosition(position)
            .setLength(length)
            .build()

    fun readAll(source: SabrPlaybackDataSource): ByteArray {
        val data = ByteArrayOutputStream()
        val buffer = ByteArray(3)
        while (true) {
            val count = source.read(buffer, 0, buffer.size)
            if (count == C.RESULT_END_OF_INPUT) return data.toByteArray()
            data.write(buffer, 0, count)
        }
    }
}
