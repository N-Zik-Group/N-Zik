package app.n_zik.innertube

import app.n_zik.innertube.models.BrowseResponse
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test

class YtMusicArtistVideoContinuationTest {
    @Test
    fun `grid and append responses preserve a video and its inline next page token`() {
        val json = Json { explicitNulls = false; ignoreUnknownKeys = true }
        val rows = """[
            {"musicTwoRowItemRenderer":{"navigationEndpoint":{"watchEndpoint":{"videoId":"clip",
                "watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_OMV"}}
            }},"title":{"runs":[{"text":"Clip"}]}}},
            {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next-page"}}}}
        ]"""
        val responses = listOf(
            """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":$rows}}]}""",
            """{"onResponseReceivedCommands":[{"appendContinuationItemsAction":{"continuationItems":$rows}}]}""",
            """{"continuationContents":{"gridContinuation":{"items":$rows}}}""",
        )
        for (response in responses) {
            val page = requireNotNull(YtMusic.parseArtistItemsContinuation(json.decodeFromString<BrowseResponse>(response)))
            assertInstanceOf(Innertube.VideoItem::class.java, page.items.single())
            assertEquals("clip", page.items.single().key)
            assertEquals("next-page", page.continuation)
        }
    }
}
