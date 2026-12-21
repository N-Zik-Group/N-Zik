package app.n_zik.innertube.requests.catalogue

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.renderers.MusicTwoRowItemRenderer

class BrowseVideoBadgeTest {
    @Test
    fun `category videos keep badges from two row and responsive renderers including fallback endpoints`() {
        val json = Json { explicitNulls = false }
        val endpoint = """{"watchEndpoint":{"videoId":"video","watchEndpointMusicSupportedConfigs":{
            "watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_OMV"}
        }}}"""
        val badge = """{"musicInlineBadgeRenderer":{"icon":{"iconType":"MUSIC_EXPLICIT_BADGE"}}}"""
        for (marked in listOf(false, true)) {
            val badges = if (marked) "[$badge]" else "[]"
            val tile = json.decodeFromString<MusicTwoRowItemRenderer>(
                """{"title":{"runs":[{"text":"Clip"}]},"navigationEndpoint":$endpoint,"subtitleBadges":$badges}""",
            )
            fun row(run: String) = json.decodeFromString<MusicResponsiveListItemRenderer>(
                """{"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[$run]}}}],
                    "navigationEndpoint":$endpoint,"badges":$badges}""",
            ).toCategoryItem()
            val regular = row("""{"text":"Clip","navigationEndpoint":$endpoint}""")
            val fallback = row("""{"text":"Clip"}""")
            for (item in listOf(tile.toItem(), regular, fallback)) {
                val video = assertInstanceOf(Innertube.VideoItem::class.java, item)
                assertEquals(marked, video.explicit)
                assertEquals("Clip", video.title)
                assertEquals("video", video.key)
                assertEquals(true, video.isOfficialMusicVideo)
            }
        }
    }
}
