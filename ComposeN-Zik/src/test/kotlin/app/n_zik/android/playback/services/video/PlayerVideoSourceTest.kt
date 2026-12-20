package app.n_zik.android.playback.services.video

import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrFormatId
import com.metrolist.innertubex.sabr.SabrVideoVariant
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

import app.n_zik.android.playback.services.streaming.capturePlaybackTransportSession

@OptIn(ExperimentalSabrApi::class)
class PlayerVideoSourceTest {
    @Test
    fun `video attestation fills only a missing token without changing the bootstrap context`() = runTest {
        val bootstrap = SabrBootstrap(
            videoId = "abcdefghijk",
            serverAbrStreamingUrl = "https://example.invalid/stream",
            videoPlaybackUstreamerConfig = byteArrayOf(1),
            clientName = 1,
            clientVersion = "1",
            audioFormat = SabrFormatId(140, 3L),
            discardVideoFormat = SabrFormatId(136, 1L),
            discardVideoHeight = 720,
            durationMs = 50_000L,
            contentLengthBytes = 90L,
            mimeType = "audio/mp4",
            tokenVisitorData = "visitor",
        )
        assertSame(bootstrap, bootstrap.withVideoAttestation(null))
        assertSame(bootstrap, bootstrap.withVideoAttestation { null })
        val prepared = bootstrap.withVideoAttestation { byteArrayOf(2) }
        assertArrayEquals(byteArrayOf(2), prepared.poToken)
        assertEquals(bootstrap, prepared.copy(poToken = null))
        assertSame(prepared, prepared.withVideoAttestation { error("Already supplied") })
        assertNull(bootstrap.poToken)
    }

    @Test
    fun `automatic quality saves data on metered networks without overriding manual choices`() {
        assertEquals(480, videoQualityForNetwork(0, true))
        assertEquals(Int.MAX_VALUE, videoHeightLimit(videoQualityForNetwork(0, false)))
        assertEquals(1080, videoQualityForNetwork(1080, true))
        assertEquals(360, videoQualityForNetwork(360, false))
    }

    @Test
    fun `Auto respects offered heights and only upgrades one level after sustained headroom`() {
        val policy = AutoVideoQuality()
        val heights = listOf(1080, 720, 360, 144)
        assertEquals(360, policy.choose(1_000, heights, 1080, false, false, VideoRate(1_000, 900)))
        assertEquals(360, policy.choose(2_000, heights, 360, false, false, VideoRate(2_000, 12_000)))
        assertEquals(360, policy.choose(8_000, heights, 360, false, false, VideoRate(8_000, 12_000)))
        assertEquals(360, policy.choose(14_000, heights, 360, false, false, VideoRate(8_000, 12_000)))
        assertEquals(720, policy.choose(14_000, heights, 360, false, false, VideoRate(14_000, 12_000)))
        assertEquals(360, policy.choose(15_000, heights, 720, true, false, null))
        assertEquals(720, policy.choose(16_000, listOf(1080, 720), 1080, true, false, null))
        assertEquals(720, policy.choose(30_000, heights, 720, false, false, VideoRate(18_000, 400)))
    }

    @Test
    fun `Auto ignores short stalls and the seek grace period before a four second downgrade`() {
        val policy = AutoVideoQuality()
        assertEquals(false, policy.stalled(0, true))
        assertEquals(false, policy.stalled(3_999, true))
        assertEquals(false, policy.stalled(4_000, false))
        policy.reset(4_500, graceMs = 2_000)
        assertEquals(false, policy.stalled(5_000, true))
        assertEquals(false, policy.stalled(6_500, true))
        assertEquals(false, policy.stalled(10_499, true))
        assertEquals(true, policy.stalled(10_500, true))
        assertEquals(480, policy.choose(10_500, listOf(1080, 720, 480), 720, false, true, null))
    }

    @Test
    fun `direct choices use only advertised and currently selected heights`() = runTest {
        val owner = capturePlaybackTransportSession()
        val source = PlayerVideoSource.Direct(
            mockk(), emptyMap(), "video/mp4", owner, 480, listOf(360, 1080, 360, 0, -1),
        )
        val clip = PlayerVideoStream(PlayerVideoCandidate("abcdefghijk", false), source, 50_000L) { true }
        assertEquals(listOf(1080, 480, 360), clip.availableHeights)
        assertSame(clip, clip.withQuality(720))
        val only = PlayerVideoSource.Direct(mockk(), emptyMap(), "video/mp4", owner, 480, emptyList())
        val single = PlayerVideoStream(PlayerVideoCandidate("abcdefghijk", false), only, 50_000L) { true }
        assertSame(single, single.withQuality(144))
        assertEquals(720, videoHeightLimit(-1))
    }

    @Test
    fun `SABR Auto switches within the video session and keeps the original audio format and clock`() = runTest {
        val low = SabrVideoVariant(SabrFormatId(136, 1L), 1280, 720, 1_000, "video/mp4", 100L)
        val high = SabrVideoVariant(SabrFormatId(272, 2L), 7680, 4320, 5_000, "video/webm", 500L)
        val bootstrap = SabrBootstrap(
            videoId = "abcdefghijk",
            serverAbrStreamingUrl = "https://example.invalid/stream",
            videoPlaybackUstreamerConfig = byteArrayOf(1),
            clientName = 1,
            clientVersion = "1",
            audioFormat = SabrFormatId(140, 3L),
            discardVideoFormat = low.format,
            discardVideoHeight = low.height,
            durationMs = 50_000L,
            contentLengthBytes = 90L,
            mimeType = "audio/mp4",
            videoVariants = listOf(low, high),
        ).withVideoVariant(low)
        val owner = capturePlaybackTransportSession()
        val source = PlayerVideoSource.Sabr(bootstrap, low.contentLengthBytes, owner, low.mimeType)
        val clip = PlayerVideoStream(PlayerVideoCandidate(bootstrap.videoId, false), source, bootstrap.durationMs) { true }
        assertEquals(listOf(4320, 720), clip.availableHeights)
        val replacement = checkNotNull(clip.withQuality(0))
        val selected = replacement.source as PlayerVideoSource.Sabr
        assertSame(owner, selected.owner)
        assertEquals(bootstrap.audioFormat, selected.bootstrap.audioFormat)
        assertEquals(high.format, selected.bootstrap.selectedVideoFormat)
        assertEquals(high.contentLengthBytes, selected.contentLength)
        assertEquals(high.mimeType, selected.mimeType)
        assertEquals(clip.videoId, replacement.videoId)
        assertEquals(50_000L, replacement.positionForAudio(60_000))
        assertEquals(0L, replacement.positionForVideo(-1))
        assertEquals(720, replacement.withQuality(1080)?.selectedHeight)
        assertEquals(720, replacement.withQuality(144)?.selectedHeight)
        assertEquals(720, clip.selectedHeight)
    }

    @Test
    fun `old sessions cannot request a new video URL`() = runTest {
        val current = capturePlaybackTransportSession()
        val stale = current.copy(accountGeneration = current.accountGeneration - 1)
        val source = PlayerVideoSource.Direct(mockk(), emptyMap(), "video/mp4", stale, 360, listOf(360, 720))
        val clip = PlayerVideoStream(PlayerVideoCandidate("abcdefghijk", false), source, null) { true }
        assertNull(clip.withQuality(720))
    }

    @Test
    fun `resolve clip even when its only transport is SABR`() {
        val bootstrap = mockk<SabrBootstrap> {
            every { videoId } returns "abcdefghijk"
            every { selectedVideoHeight } returns 720
            every { videoVariants } returns emptyList()
        }
        val stream = mockk<ExtractedStream> {
            every { videoId } returns "abcdefghijk"
            every { sabrVideoBootstrap } returns bootstrap
            every { videoContentLengthBytes } returns 100L
            every { videoMimeType } returns "video/mp4"
        }

        val source = playerVideoSource(stream, capturePlaybackTransportSession()) as PlayerVideoSource.Sabr

        assertSame(bootstrap, source.bootstrap)
        assertEquals(listOf(720), source.availableHeights)

        every { bootstrap.videoId } returns "abcdefghijl"
        assertNull(playerVideoSource(stream, capturePlaybackTransportSession()))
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
