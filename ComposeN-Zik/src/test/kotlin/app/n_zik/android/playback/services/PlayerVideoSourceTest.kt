package app.n_zik.android.playback.services

import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

@OptIn(ExperimentalSabrApi::class)
class PlayerVideoSourceTest {
    @Test
    fun `resolve clip even when its only transport is SABR`() {
        val bootstrap = mockk<SabrBootstrap>()
        val stream = mockk<ExtractedStream> {
            every { sabrVideoBootstrap } returns bootstrap
            every { videoContentLengthBytes } returns 100L
            every { videoMimeType } returns "video/mp4"
        }

        val source = playerVideoSource(stream, capturePlaybackTransportSession()) as PlayerVideoSource.Sabr

        assertSame(bootstrap, source.bootstrap)
    }

    @Test
    fun `a SABR audio response cannot be opened as progressive video`() {
        val stream = mockk<ExtractedStream> {
            every { sabrVideoBootstrap } returns null
            every { sabrBootstrap } returns mockk()
        }

        assertNull(playerVideoSource(stream, capturePlaybackTransportSession()))
    }
}
