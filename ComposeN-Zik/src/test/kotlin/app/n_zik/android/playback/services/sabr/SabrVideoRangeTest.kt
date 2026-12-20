package app.n_zik.android.playback.services.sabr

import java.io.IOException
import androidx.media3.common.util.UnstableApi
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrChunk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.request

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SabrVideoRangeTest {
    private fun readSegment(size: Int, length: Long, video: Boolean) {
        val header = SabrChunk(ByteArray(788), 0L, true, null, null, null)
        val segment = SabrChunk(ByteArray(size) { 1 }, 788L, false, null, 0L, null)
        val source = SabrPlaybackDataSource(length, { flowOf(header, segment) }, durationMs = 0L, video = video)
        try {
            assertEquals(length, source.open(request()))
            val buffer = ByteArray(788)
            assertEquals(788, source.read(buffer, 0, buffer.size))
            assertEquals(788, source.read(buffer, 0, buffer.size))
            assertEquals(1, buffer.first().toInt())
        } finally {
            source.close()
        }
    }

    @Test
    fun acceptsObservedVideoSegmentButKeepsAudioCap() {
        readSegment(14_893_126, 390_421_540L, video = true)
        assertThrows(IOException::class.java) {
            readSegment(8 * 1024 * 1024 + 1, 390_421_540L, video = false)
        }
    }

    @Test
    fun videoStillRejectsOversizeAndOutOfBoundsSegments() {
        assertThrows(IOException::class.java) {
            readSegment(16 * 1024 * 1024 + 1, 390_421_540L, video = true)
        }
        assertThrows(IOException::class.java) {
            readSegment(1024, 788L + 1023, video = true)
        }
    }
}
