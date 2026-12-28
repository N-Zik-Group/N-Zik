package app.n_zik.innertube.requests.playback

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.utils.from

class MusicVideoCounterpartTest {
    @Test
    fun `counterpart copy retains its three field JVM contract`() {
        val methods = MusicVideoCounterpart::class.java.declaredMethods
        assertEquals(3, methods.single { it.name == "copy" }.parameterCount)
        assertEquals(6, methods.single { it.name == "copy\$default" }.parameterCount)
    }

    @Test
    fun `video search preserves the destination badge`() {
        val content = Json { explicitNulls = false }.decodeFromString<MusicShelfRenderer.Content>(
            """{"musicResponsiveListItemRenderer":{
                "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                    {"text":"Clip","navigationEndpoint":{"watchEndpoint":{"videoId":"officialClip"}}}
                ]}}}],
                "badges":[{"musicInlineBadgeRenderer":{"icon":{"iconType":"MUSIC_EXPLICIT_BADGE"}}}]
            }}""",
        )
        val clip = requireNotNull(Innertube.VideoItem.from(content))
        assertEquals("officialClip", clip.key)
        assertTrue(clip.explicit)
    }

    @Test
    fun `mapped clock holds the next frame between segments and the last frame after them`() {
        val map = MusicVideoPositionMap(
            listOf(MusicVideoSegment(500, 300, 500), MusicVideoSegment(9_000, 2_000, 1_000)),
        )
        assertTrue(map.isGap(499))
        assertFalse(map.isGap(500))
        assertFalse(map.isGap(999))
        for (time in listOf(1_000L, 5_000L, 8_999L)) {
            assertTrue(map.isGap(time))
            assertEquals(2_000L, map.mapPosition(time))
        }
        assertFalse(map.isGap(9_000))
        assertEquals(2_001L, map.mapPosition(9_001))
        assertTrue(map.isGap(10_000))
        assertEquals(3_000L, map.mapPosition(10_000))
    }

    @Test
    fun `resolves a counterpart and maps the position in either direction`() {
        val response = response(
            """{"primaryVideoStartTimeMilliseconds":"1000",
                "counterpartVideoStartTimeMilliseconds":"6000",
                "durationMilliseconds":"8000"}""",
        )
        val destination = parseMusicVideoCounterpart(response, "studioTrack")
        val video = destination?.counterpart
        assertEquals("officialClip", video?.targetVideoId)
        assertEquals(true, destination?.explicit)
        assertEquals("MUSIC_VIDEO_TYPE_OMV", video?.targetMusicVideoType)
        assertEquals(7_250L, video?.positionMap?.mapPosition(2_250))
        assertEquals(6_000L, video?.positionMap?.mapPosition(0))
        assertEquals(14_000L, video?.positionMap?.mapPosition(25_000))

        val reverse = parseMusicVideoCounterpart(response, "officialClip")
        val track = reverse?.counterpart
        assertEquals("studioTrack", track?.targetVideoId)
        assertEquals(false, reverse?.explicit)
        assertEquals(2_250L, track?.positionMap?.mapPosition(7_250))
    }

    @Test
    fun `transcript seeks preserve offsets and skip gaps in the clip`() {
        val map = MusicVideoPositionMap(
            listOf(MusicVideoSegment(0, 3_000, 6_000), MusicVideoSegment(6_000, 12_000, 4_000)),
        )
        assertEquals(0L, map.unmapPosition(900))
        assertEquals(6_000L, map.unmapPosition(10_000))
        assertEquals(7_500L, map.unmapPosition(map.mapPosition(7_500)))
        assertEquals(10_000L, map.unmapPosition(20_000))
    }

    @Test
    fun `ignores unrelated rows and retains the clip when the segment is malformed`() {
        val response = response("""{"durationMilliseconds":"unknown"}""")
        val video = parseMusicVideoCounterpart(response, "studioTrack")?.counterpart
        assertEquals("officialClip", video?.targetVideoId)
        assertNull(video?.positionMap)
        assertNull(parseMusicVideoCounterpart(response, "unrelatedId"))
    }

    @Test
    fun `each direction sorts valid segments by its own clock`() {
        val response = response("""
            {"primaryVideoStartTimeMilliseconds":2000,"counterpartVideoStartTimeMilliseconds":2000,"durationMilliseconds":200},
            {"primaryVideoStartTimeMilliseconds":0,"counterpartVideoStartTimeMilliseconds":5000,"durationMilliseconds":200},
            {"primaryVideoStartTimeMilliseconds":300,"counterpartVideoStartTimeMilliseconds":7500,"durationMilliseconds":0},
            {"primaryVideoStartTimeMilliseconds":500,"counterpartVideoStartTimeMilliseconds":1000,"durationMilliseconds":200}
        """)
        val forward = parseMusicVideoCounterpart(response, "studioTrack")?.counterpart?.positionMap
        val reverse = parseMusicVideoCounterpart(response, "officialClip")?.counterpart?.positionMap
        assertEquals(5_100L, forward?.mapPosition(100))
        assertEquals(1_000L, forward?.mapPosition(250))
        assertEquals(550L, reverse?.mapPosition(1_050))
        assertEquals(100L, reverse?.mapPosition(5_100))
    }

    private fun response(segment: String) = Json.parseToJsonElement(
        """{"contents":[
            {"playlistPanelVideoRenderer":{"videoId":"unrelatedId"}},
            {"playlistPanelVideoWrapperRenderer":{
                "primaryRenderer":{"playlistPanelVideoRenderer":{"videoId":"studioTrack"}},
                "counterpart":[{
                    "counterpartRenderer":{"playlistPanelVideoRenderer":{
                        "videoId":"officialClip",
                        "badges":[{"musicInlineBadgeRenderer":{"icon":{"iconType":"MUSIC_EXPLICIT_BADGE"}}}],
                        "navigationEndpoint":{"watchEndpoint":{"watchEndpointMusicSupportedConfigs":{
                            "watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_OMV"}
                        }}}
                    }},
                    "segmentMap":{"segment":[$segment]}
                }]
            }}
        ]}""",
    ).jsonObject
}
