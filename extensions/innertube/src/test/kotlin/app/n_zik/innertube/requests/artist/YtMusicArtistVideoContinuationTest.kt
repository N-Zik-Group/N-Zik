package app.n_zik.innertube.requests.artist

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test

import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic

class YtMusicArtistVideoContinuationTest {
    @Test
    fun `grid and append responses preserve a video and its inline next page token`() {
        val json = Json { explicitNulls = false; ignoreUnknownKeys = true }
        val rows = """[
            {"musicTwoRowItemRenderer":{"navigationEndpoint":{"watchEndpoint":{"videoId":"clip",
                "watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_OMV"}}
            }},"title":{"runs":[{"text":"Clip"}]},
                "subtitleBadges":[{"musicInlineBadgeRenderer":{"icon":{"iconType":"MUSIC_EXPLICIT_BADGE"}}}]}},
            {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next-page"}}}}
        ]"""
        val responses = listOf(
            """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":$rows}}]}""",
            """{"onResponseReceivedCommands":[{"appendContinuationItemsAction":{"continuationItems":$rows}}]}""",
            """{"continuationContents":{"gridContinuation":{"items":$rows}}}""",
            """{"continuationContents":{"gridContinuation":{"items":$rows}}}"""
                .replace("\"navigationEndpoint\"", """ "aspectRatio":"SQUARE","navigationEndpoint" """),
        )
        for (response in responses) {
            val page = requireNotNull(YtMusic.parseArtistItemsContinuation(json.decodeFromString<BrowseResponse>(response)))
            val item = assertInstanceOf(Innertube.VideoItem::class.java, page.items.single())
            assertEquals(true, item.explicit)
            assertEquals("clip", item.key)
            assertEquals("next-page", page.continuation)
        }
    }
}
