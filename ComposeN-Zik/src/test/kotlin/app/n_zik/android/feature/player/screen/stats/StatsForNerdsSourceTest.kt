package app.n_zik.android.feature.player.screen.stats

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import app.n_zik.android.R
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo

class StatsForNerdsSourceTest {
    @Test fun databaseOnlyFillsMissingValuesForTheExactFile() {
        val format = app.n_zik.android.models.Format("song", itag = 251, mimeType = "audio/webm",
            contentLength = 1000, lastModified = 123, sampleRate = 48000)
        val row = format.copy(bitrate = 142000, sampleRate = 44100)
        assertEquals(142000L, format.withStoredQuality(row).bitrate)
        assertEquals(48000, format.withStoredQuality(row).sampleRate)
        for (different in listOf(row.copy(songId = "other"), row.copy(itag = 140), row.copy(contentLength = 900),
            row.copy(lastModified = 122), row.copy(mimeType = "audio/mp4"), row.copy(lastModified = null))) {
            assertNull(format.withStoredQuality(different).bitrate)
        }
        assertNull(format.copy(lastModified = null).withStoredQuality(row).bitrate)
    }

    @Test fun downloadedQualityUsesTheFileEvenWhenTheSettingWasAutoOrHigh() {
        for (requested in listOf("Auto", "High", "Low", null)) {
            val format = app.n_zik.android.models.Format("track", itag = 139, bitrate = 48000, downloadQuality = requested)
            val file = PlaybackAudioSourceInfo("track", PlaybackSourceType.Downloaded, format)
            assertEquals(R.string.audio_quality_format_low, sourceQualityLevel(file))
            assertEquals("LQ", qualityBadgeLabel(qualityBadge(file)))
            assertNull(sourceQualityLevel(file.copy(format = null)))
        }
    }

    @Test fun streamAndDownloadReportTheSameRenditionAndBitrateTier() {
        for (type in listOf(PlaybackSourceType.Stream, PlaybackSourceType.Cached, PlaybackSourceType.Downloaded)) {
            val format = app.n_zik.android.models.Format("track", itag = 251, bitrate = 142000)
            val source = PlaybackAudioSourceInfo("track", type, format)
            assertEquals(R.string.audio_quality_format_high, sourceQualityLevel(source))
            assertEquals("SQ", qualityBadgeLabel(qualityBadge(source)))
        }
    }

    @Test fun estimateOnlyUsesLocalLosslessFileLengthAndItsOwnDuration() {
        val format = app.n_zik.android.models.Format("flac", contentLength = 27283L)
        val local = PlaybackAudioSourceInfo("flac", PlaybackSourceType.OnDevice, format,
            sourceMime = "audio/flac", localDurationMs = 12000L)
        assertEquals(18L, local.estimatedLocalKbps())
        assertNull(local.copy(localDurationMs = 0).estimatedLocalKbps())
        assertNull(local.copy(format = format.copy(bitrate = 123456)).estimatedLocalKbps())
        assertNull(local.copy(type = PlaybackSourceType.Stream).estimatedLocalKbps())
        assertNull(local.copy(sourceMime = "audio/opus").estimatedLocalKbps())
        assertNull(local.copy(format = format.copy(contentLength = Long.MAX_VALUE)).estimatedLocalKbps())
    }

    @Test fun sameOpusTagCanHaveTwoDifferentTiers() {
        fun label(rate: Long) = qualityBadgeLabel(qualityBadge(PlaybackAudioSourceInfo(
            "track", PlaybackSourceType.Stream, app.n_zik.android.models.Format("track", itag = 251, bitrate = rate),
        )))
        assertEquals("SQ", label(142000))
        assertEquals("HQ", label(192000))
    }

    @Test fun badgeSeparatesLossyBitratesFromLosslessResolution() {
        fun badge(mime: String, depth: Int? = null, hz: Int? = 96000, bitrate: Long = 320000L) = qualityBadge(
            PlaybackAudioSourceInfo("track", PlaybackSourceType.OnDevice,
                app.n_zik.android.models.Format("track", bitrate = bitrate, sampleRate = hz),
                sourceMime = mime, bitDepth = depth),
        )
        assertEquals(R.drawable.audio_hifi, badge("audio/flac", 16, 44100, 120000))
        assertEquals(R.drawable.audio_hifi, badge("audio/alac", 24, 48000))
        assertEquals(R.drawable.audio_hifi, badge("audio/raw", 16, 44100))
        assertEquals(R.drawable.audio_hifi, badge("audio/flac", 16, 96000))
        assertEquals(R.drawable.audio_hifi, badge("audio/flac", 24, null))
        assertEquals(R.drawable.audio_hifi, badge("audio/alac", null, 96000))
        assertEquals(R.drawable.audio_hires, badge("audio/flac", 24, 88200))
        assertEquals(R.drawable.audio_hires, badge("audio/alac", 24, 96000))
        assertEquals(R.drawable.audio_hires, badge("audio/raw", 32, 192000))
        assertEquals(R.drawable.audio_quality, badge("audio/raw"))
        assertEquals(R.drawable.audio_quality, badge("audio/unknown", 24))
        assertEquals(R.drawable.audio_quality, badge("audio/opus", bitrate = 0))
        assertEquals(R.drawable.audio_lq, badge("audio/aac", bitrate = 48000))
        assertEquals(R.drawable.audio_lq, badge("audio/opus", bitrate = 63999))
        assertEquals(R.drawable.audio_sq, badge("audio/opus", bitrate = 64000))
        assertEquals(R.drawable.audio_sq, badge("audio/aac", bitrate = 128000))
        assertEquals(R.drawable.audio_sq, badge("audio/opus", bitrate = 137000))
        assertEquals(R.drawable.audio_sq, badge("audio/mpeg", bitrate = 191999))
        assertEquals(R.drawable.audio_hq, badge("audio/mpeg", bitrate = 192000))
        assertEquals(R.drawable.audio_hq, badge("audio/opus", 24))
        for ((itag, expected) in mapOf(139 to R.drawable.audio_lq, 251 to R.drawable.audio_sq, 774 to R.drawable.audio_hq)) {
            val stream = PlaybackAudioSourceInfo("track", PlaybackSourceType.Stream,
                app.n_zik.android.models.Format("track", itag = itag))
            assertEquals(expected, qualityBadge(stream))
        }
        assertEquals(R.drawable.audio_hq, badge("audio/mp4a-latm", bitrate = 256000))
        assertEquals(R.drawable.audio_hq, badge("audio/mpeg", bitrate = 320000))
    }

    @Test fun qualityUsesTheSelectedTrackOnly() {
        for (type in PlaybackSourceType.entries) {
            val source = PlaybackAudioSourceInfo("track", type)
            assertEquals(source, matchingAudioSource("queue/track", source))
            assertNull(matchingAudioSource("other", source))
            assertNull(matchingAudioSource("", source.copy(songId = "")))
        }
        assertNull(matchingAudioSource("track", null))
    }

    @Test fun qualityUsesKnownRenditionsOnly() {
        assertEquals(R.string.audio_quality_format_high, qualityLabelResource(251))
        assertEquals(R.string.audio_quality_format_medium, qualityLabelResource(250))
        assertNull(qualityLabelResource(999))
        assertNull(qualityLabelResource(null))
    }

    @Test
    fun `only complete cache reports one hundred percent`() {
        assertEquals(99, cacheProgressPercent(996, 1000))
        assertEquals(99, cacheProgressPercent(Long.MAX_VALUE - 1, Long.MAX_VALUE))
        assertEquals(100, cacheProgressPercent(1000, 1000))
        assertEquals(0, cacheProgressPercent(0, 0))
    }

    @Test
    fun `known source labels are independent of whether stream client is known`() {
        assertEquals(R.string.storage_breakdown_streamed_audio, playbackSourceLabelResource(PlaybackSourceType.Stream))
        assertEquals(R.string.library_cached_title, playbackSourceLabelResource(PlaybackSourceType.Cached))
        assertEquals(R.string.library_downloaded_title, playbackSourceLabelResource(PlaybackSourceType.Downloaded))
        assertEquals(R.string.library_on_device_title, playbackSourceLabelResource(PlaybackSourceType.OnDevice))
        assertEquals(R.string.audio_quality_format_unknown, playbackSourceLabelResource(null))
    }
    @Test
    fun `streaming client is shown only for the selected streaming source`() {
        assertEquals("WEB_REMIX", streamClientDisplayValue(PlaybackSourceType.Stream, "WEB_REMIX", "Unknown"))
        assertEquals("Unknown", streamClientDisplayValue(PlaybackSourceType.Stream, " ", "Unknown"))
        assertNull(streamClientDisplayValue(PlaybackSourceType.Cached, "WEB_REMIX", "Unknown"))
        assertNull(streamClientDisplayValue(PlaybackSourceType.Downloaded, "WEB_REMIX", "Unknown"))
        assertNull(streamClientDisplayValue(PlaybackSourceType.OnDevice, "WEB_REMIX", "Unknown"))
        assertNull(streamClientDisplayValue(null, null, "Unknown"))
    }

    @Test
    fun `fractional sample rates retain exact decimal digits in the display locale`() {
        assertEquals("44.1", fractionalKilohertz(44_100, Locale.US))
        assertEquals("44,1", fractionalKilohertz(44_100, Locale.FRANCE))
        assertEquals("22.051", fractionalKilohertz(22_051, Locale.US))
    }
}
