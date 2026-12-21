package app.n_zik.android.playback.services.metadata

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.playback.services.streaming.InnerTubeXPlayer
import app.n_zik.android.playback.services.streaming.PlaybackData
import app.n_zik.android.playback.services.streaming.PlaybackTransport
import app.n_zik.android.playback.services.streaming.formatFromRepresentation
import app.n_zik.android.models.Format
import app.n_zik.innertube.models.responses.PlayerResponse
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality

class StoredPlaybackMetadataTest {
    @Test
    fun `metadata matches every part of the rendition and never uses the highest variant by default`() {
        val id = "exact-song"
        val exact = audioFormat(250, "audio/webm", 100, 444, 61_000)
        val higher = audioFormat(251, "audio/webm", 900, 445, 160_000)
        val response = mockk<PlayerResponse> {
            every { videoDetails } returns mockk { every { videoId } returns id }
            every { playerConfig } returns null
            every { streamingData } returns PlayerResponse.StreamingData(null, listOf(higher, exact), 100)
        }

        val matched = response.technicalFormatFor(id, "250|audio/webm|100|444")
        assertEquals(61_000L, matched?.bitrate)
        assertEquals(48_000, matched?.sampleRate)
        assertEquals(2, matched?.audioChannels)
        assertEquals(-8f, matched?.loudnessDb)
        assertNull(matched?.playbackUrl)
        for (differentIdentity in listOf(
            "249|audio/webm|100|444", "250|audio/mp4|100|444", "250|audio/webm|101|444",
            "250|audio/webm|100|445", "250|audio/webm|100|sabr:444:hash",
        )) assertNull(response.technicalFormatFor(id, differentIdentity))
        assertNull(response.technicalFormatFor("other-song", "250|audio/webm|100|444"))
    }

    @Test
    fun `metadata uses direct URL revision before the response last modified`() {
        val id = "exact-song"
        val audio = audioFormat(250, "audio/webm", 100, 444, 61_000)
            .copy(url = "https://example.test/bytes?lmt=445")
        val response = mockk<PlayerResponse> {
            every { videoDetails } returns mockk { every { videoId } returns id }
            every { playerConfig } returns null
            every { streamingData } returns PlayerResponse.StreamingData(null, listOf(audio), 100)
        }
        assertEquals(445L, response.technicalFormatFor(id, "250|audio/webm|100|445")?.lastModified)
        assertNull(response.technicalFormatFor(id, "250|audio/webm|100|444"))
    }

    @Test
    fun `cipher only metadata rejects last modified when its embedded URL has another revision`() {
        val id = "exact-song"
        val cipher = "s=unused&url=https%3A%2F%2Fexample.test%2Fbytes%3Ftoken%3Ddemo%26lmt%3D445&sp=sig"
        val audio = audioFormat(250, "audio/webm", 100, 444, 61_000)
        val signatureOnly = audio.copy(signatureCipher = cipher)
        val legacyCipher = audio.copy(url = "", signatureCipher = "", cipher = cipher)
        for (candidate in listOf(signatureOnly, legacyCipher)) {
            val response = mockk<PlayerResponse> {
                every { videoDetails } returns mockk { every { videoId } returns id }
                every { playerConfig } returns null
                every { streamingData } returns PlayerResponse.StreamingData(null, listOf(candidate), 100)
            }
            assertEquals(445L, response.technicalFormatFor(id, "250|audio/webm|100|445")?.lastModified)
            assertNull(response.technicalFormatFor(id, "250|audio/webm|100|444"))
        }
    }

    @Test
    fun `metadata prefers finite player config loudness before the rendition fallback`() {
        val id = "exact-song"
        val identity = "250|audio/webm|100|444"
        var format = audioFormat(250, "audio/webm", 100, 444, 61_000)
        var config = PlayerResponse.PlayerConfig.AudioConfig(-1f, -19f)
        val response = mockk<PlayerResponse> {
            every { videoDetails } returns mockk { every { videoId } returns id }
            every { playerConfig } answers { PlayerResponse.PlayerConfig(config) }
            every { streamingData } answers { PlayerResponse.StreamingData(null, listOf(format), 100) }
        }

        assertEquals(-1f, response.technicalFormatFor(id, identity)?.loudnessDb)
        config = PlayerResponse.PlayerConfig.AudioConfig(Float.NaN, Float.POSITIVE_INFINITY)
        val fallback = response.technicalFormatFor(id, identity)
        assertEquals(-8f, fallback?.loudnessDb)
        assertNull(fallback?.perceptualLoudnessDb)
        format = format.copy(loudnessDb = Double.NEGATIVE_INFINITY)
        assertNull(response.technicalFormatFor(id, identity)?.loudnessDb)
    }

    @Test
    fun `enrichment fills absent fields without adopting download quality or playback URL`() {
        val existing = Format("same", itag = 250, bitrate = 100L, downloadQuality = "High")
        val response = existing.copy(
            bitrate = 200L, audioChannels = 2, sampleRate = 48_000, loudnessDb = Float.NaN,
            playbackUrl = "https://example.test/unrelated", downloadQuality = "Low",
        )
        assertEquals(
            existing.copy(audioChannels = 2, sampleRate = 48_000),
            existing.withMissingPlaybackFields(response),
        )
    }

    @Test
    fun `Room protects other downloads and only replaces legacy fields with independently verified data`() {
        val identity = "250|audio/webm|100|444"
        val format = checkNotNull(formatFromRepresentation("same", identity))
        val tracking = "https://example.test/legacy-tracking"
        val legacy = format.copy(lastModified = null, bitrate = 100L, playbackUrl = tracking, downloadQuality = "High")
        assertTrue(preserveLegacyDownloadFormat(legacy, format, "High"))
        assertNull(storedPlaybackRoomFormat(legacy, format, identity, "High", fromCompletedDownload = true))
        assertNull(storedPlaybackRoomFormat(legacy, format, identity, null, fromCompletedDownload = true))

        val recovered = format.copy(bitrate = 200L, audioChannels = 2)
        assertEquals(
            recovered.copy(downloadQuality = "High", playbackUrl = tracking),
            storedPlaybackRoomFormat(legacy, recovered, identity, "High", fromCompletedDownload = true),
        )
        val otherRevision = format.copy(lastModified = 443L)
        assertNull(storedPlaybackRoomFormat(otherRevision, recovered, identity, null, fromCompletedDownload = false))
        val otherTransport = format.copy(bitrate = 100L, loudnessDb = -17f)
        assertEquals(
            recovered,
            storedPlaybackRoomFormat(otherTransport, recovered, identity, null, fromCompletedDownload = false),
        )
    }

    @Test
    fun `verified cache retires download quality and retains tracking only for its rendition`() {
        val identity = "250|audio/webm|100|444"
        val cached = checkNotNull(formatFromRepresentation("same", identity)).copy(bitrate = 61_000L)
        val tracking = "https://example.test/download-tracking"
        val previous = cached.copy(downloadQuality = "High", playbackUrl = tracking, audioChannels = 2)

        assertEquals(
            cached.copy(playbackUrl = tracking, audioChannels = 2),
            storedPlaybackRoomFormat(previous, cached, identity, null, fromCompletedDownload = false),
        )
        assertEquals(
            cached,
            storedPlaybackRoomFormat(
                previous.copy(lastModified = 443L), cached, identity, null, fromCompletedDownload = false,
            ),
        )
    }

    @Test
    fun `raw miss uses recorded extraction quality and accepts only exact progressive metadata`() = runTest {
        val id = "exact-song"
        val mime = "audio/webm; codecs=\"opus\""
        val identity = "251|$mime|100|445"
        val current = checkNotNull(formatFromRepresentation(id, identity))
        val format = audioFormat(251, mime, 100, 444, 150_000)
        fun candidate(
            songId: String = id,
            transport: PlaybackTransport = PlaybackTransport.Progressive,
            rendition: PlayerResponse.StreamingData.Format = format,
            revision: Long = 445L,
        ): InnerTubeXPlayer.PlaybackData = mockk {
            every { videoDetails } returns mockk { every { videoId } returns songId }
            every { this@mockk.transport } returns transport
            every { this@mockk.format } returns rendition
            every { streamUrl } returns "https://example.test/bytes?lmt=$revision"
            every { audioConfig } returns PlayerResponse.PlayerConfig.AudioConfig(-6f, -20f)
        }

        for (mismatch in listOf(
            candidate(songId = "other"),
            candidate(transport = PlaybackTransport.Hls),
            candidate(rendition = format.copy(itag = 250)),
            candidate(rendition = format.copy(mimeType = "audio/webm")),
            candidate(rendition = format.copy(contentLength = 101L)),
            candidate(revision = 444L),
        )) assertNull(recoverStoredPlaybackFields(current, identity, null, null, 1000L) { mismatch })

        val qualities = mutableListOf<InnerTubeXAudioQuality>()
        val matched = recoverStoredPlaybackFields(current, identity, null, InnerTubeXAudioQuality.LOW, 1000L) {
            qualities += it
            if (it == InnerTubeXAudioQuality.LOW) candidate(revision = 444L) else candidate()
        }
        assertEquals(listOf(InnerTubeXAudioQuality.LOW, InnerTubeXAudioQuality.HIGH), qualities)
        assertEquals(current.copy(bitrate = 150_000L, sampleRate = 48_000, audioChannels = 2,
            loudnessDb = -6f, perceptualLoudnessDb = -20f), matched)

        val aacMime = "audio/mp4; codecs=\"mp4a.40.2\""
        for ((itag, expectedQuality) in listOf(139 to InnerTubeXAudioQuality.LOW, 140 to InnerTubeXAudioQuality.MP4)) {
            val aacIdentity = "$itag|$aacMime|100|445"
            val aac = checkNotNull(formatFromRepresentation(id, aacIdentity))
            val recovered = recoverStoredPlaybackFields(aac, aacIdentity, null, null, 1000L) { quality ->
                assertEquals(expectedQuality, quality)
                candidate(rendition = format.copy(itag = itag, mimeType = aacMime))
            }
            assertEquals(itag, recovered?.itag)
        }

        val raw = current.copy(bitrate = 160_000L)
        val merged = recoverStoredPlaybackFields(current, identity, raw, null, 1000L) { candidate() }
        assertEquals(matched?.copy(bitrate = 160_000L), merged)
        assertEquals(raw, recoverStoredPlaybackFields(current, identity, raw, null, 1000L) { awaitCancellation() })
        assertEquals(raw, recoverStoredPlaybackFields(current, identity, raw, null, 1000L) { null })

        val channelsUnknown = checkNotNull(matched).copy(audioChannels = null)
        assertEquals(channelsUnknown, recoverStoredPlaybackFields(current, identity, channelsUnknown, null, 1000L) {
            error("Extraction cannot fill a channel-only gap")
        })
        assertNull(recoverStoredPlaybackFields(current, "251|$mime|100|sabr:445:digest", null, null, 1000L) {
            error("SABR cannot use progressive metadata")
        })
    }

    @Test
    fun `legacy cached Room row gains its revision only when verified fields cover known metadata`() {
        val identity = "251|audio/webm|137933|1714604160633551"
        val base = checkNotNull(formatFromRepresentation("same", identity))
        val legacy = base.copy(lastModified = null, bitrate = 100L, loudnessDb = -5f)
        val recovered = base.copy(bitrate = 200L, loudnessDb = -6f)
        assertEquals(recovered, storedPlaybackRoomFormat(legacy, recovered, identity, null, fromCompletedDownload = false))
        assertNull(
            storedPlaybackRoomFormat(legacy, recovered.copy(loudnessDb = null), identity, null, fromCompletedDownload = false),
        )
        assertNull(
            storedPlaybackRoomFormat(legacy.copy(contentLength = 1L), recovered, identity, null, fromCompletedDownload = false),
        )
    }

    private fun audioFormat(tag: Int, mime: String, length: Long, revision: Long, bitrate: Int) =
        PlayerResponse.StreamingData.Format(
            itag = tag, url = null, mimeType = mime, bitrate = bitrate, width = null, height = null,
            contentLength = length, quality = "tiny", fps = null, qualityLabel = null, averageBitrate = null,
            audioQuality = null, approxDurationMs = null, audioSampleRate = 48_000, audioChannels = 2,
            loudnessDb = -8.0, lastModified = revision, signatureCipher = null, cipher = null,
        )
}
