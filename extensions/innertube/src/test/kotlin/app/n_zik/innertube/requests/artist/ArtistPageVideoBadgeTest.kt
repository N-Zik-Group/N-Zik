package app.n_zik.innertube.requests.artist

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.renderers.SectionListRenderer
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test

import app.n_zik.innertube.requests.clips.items

class ArtistPageVideoBadgeTest {
    @Test
    fun `artist carousel preserves the explicit badge on videos with ordinary titles`() {
        val json = Json { explicitNulls = false }
        val badge = """{"musicInlineBadgeRenderer":{"icon":{"iconType":"MUSIC_EXPLICIT_BADGE"}}}"""
        fun videoRow(id: String, badges: String) = """
            {"musicTwoRowItemRenderer":{
                "title":{"runs":[{"text":"Clip"}]},
                "aspectRatio":"MUSIC_TWO_ROW_ITEM_THUMBNAIL_ASPECT_RATIO_RECTANGLE_16_9",
                "navigationEndpoint":{"watchEndpoint":{"videoId":"$id","watchEndpointMusicSupportedConfigs":{
                    "watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_OMV"}
                }}},
                "subtitleBadges":[$badges]
            }}
        """.trimIndent()
        val content = json.decodeFromString<SectionListRenderer.Content>(
            """{"musicCarouselShelfRenderer":{
                "header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"Videos"}]}}},
                "contents":[${videoRow("ordinary", "")},${videoRow("marked", badge)}]
            }}""",
        )
        val items = requireNotNull(ArtistPage.fromSectionListRendererContent(content)).items
        val videos = items.map { assertInstanceOf(Innertube.VideoItem::class.java, it) }
        assertEquals(listOf("Clip", "Clip"), videos.map { it.title })
        assertEquals(listOf(false, true), videos.map { it.explicit })
    }
}
