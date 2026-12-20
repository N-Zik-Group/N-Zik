package app.n_zik.android.playback.services.sabr

import java.io.EOFException

import androidx.media3.common.util.UnstableApi
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrChunk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.readAll
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.request

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SabrPlaybackProgressTest {
    @Test
    fun `a late duplicate cannot complete unknown length playback or overwrite its seek hint`() {
        val requests = mutableListOf<Long>()
        val bytes = "abc".encodeToByteArray()
        val source = SabrPlaybackDataSource(null, { time ->
            requests += time
            flowOf(
                SabrChunk(bytes, 0L, false, 1, 2_000L, 1_000L),
                SabrChunk(bytes, 0L, false, 1, 9_000L, 1_000L),
            )
        }, durationMs = 10_000L)
        try {
            source.open(request())
            assertThrows(EOFException::class.java) { readAll(source) }
            source.close()
            source.open(request(position = 1, length = 2))
            assertArrayEquals("bc".encodeToByteArray(), readAll(source))
            assertEquals(listOf(0L, 1_000L), requests)
        } finally {
            source.close()
        }
    }

    @Test
    fun `verified overlap with new bytes advances unknown length playback`() {
        val source = SabrPlaybackDataSource(null, {
            flowOf(
                SabrChunk("abc".encodeToByteArray(), 0L, false, 1, 0L, 5_000L),
                SabrChunk("cde".encodeToByteArray(), 2L, false, 2, 5_000L, 5_000L),
            )
        }, durationMs = 10_000L)
        try {
            source.open(request())
            assertArrayEquals("abcde".encodeToByteArray(), readAll(source))
        } finally {
            source.close()
        }
    }
}
