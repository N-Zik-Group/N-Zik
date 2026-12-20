package app.n_zik.android.playback.services.sabr

import androidx.media3.common.util.UnstableApi
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.chunk
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.renewalBootstrap

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SabrRenewalTest {
    @Test
    fun `two successive tokenless handoffs verify each boundary without replay`() = runTest {
        val bootstrap = renewalBootstrap()
        val first = chunk(1, "b", 0).copy(sequenceNumber = 1, durationMs = 2_000L)
        val second = chunk(2, "c", 2_000).copy(sequenceNumber = 2, durationMs = 2_000L)
        val third = chunk(3, "d", 4_000).copy(sequenceNumber = 3, durationMs = 2_000L)
        val last = chunk(4, "e", 6_000).copy(sequenceNumber = 4, durationMs = 4_000L)
        val original = SabrStreamAttempt(bootstrap, { flowOf(chunk(0, "a", initialization = true), first) })
        var attempts = 0
        val result = original.chunksWithRenewal(0L, renewalAfterMs = 1_000L, renew = {
            when (++attempts) {
                1 -> SabrStreamAttempt(bootstrap, { flowOf(first, second, third) })
                2 -> SabrStreamAttempt(bootstrap, { flowOf(third, last) })
                else -> error("Unexpected renewal")
            }
        }).toList()
        assertEquals(2, attempts)
        assertEquals("abcde", result.joinToString("") { it.data.decodeToString() })
    }
}
