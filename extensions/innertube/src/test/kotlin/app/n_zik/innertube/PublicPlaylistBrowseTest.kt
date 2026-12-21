package app.n_zik.innertube

import app.n_zik.innertube.browse.PlaylistBrowseParsing

import app.n_zik.innertube.models.Runs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class PublicPlaylistBrowseTest {
    @Test
    fun `WEB initial scoped playlist preserves track details and view model continuation`() {
        val payload = Json.parseToJsonElement(
            """{"responseContext":{"visitorData":"guest-context"},"contents":{"twoColumnBrowseResultsRenderer":{
              "tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                {"itemSectionRenderer":{"targetId":"PLtest","contents":[
                  {"lockupViewModel":{"contentId":"p4QqMKe3rwY","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
                    "metadata":{"lockupMetadataViewModel":{"title":{"content":"First song"},"metadata":{
                      "contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Artist"}}]}]}
                    }}},"contentImage":{"thumbnailViewModel":{"overlays":[{"thumbnailBottomOverlayViewModel":{
                     "badges":[{"thumbnailBadgeViewModel":{"text":"5:20"}}]}}]}},
                    "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{
                      "watchEndpoint":{"videoId":"p4QqMKe3rwY","playlistId":"PLtest"}
                    }}}}
                  }},
                  {"continuationItemViewModel":{"continuationCommand":{"innertubeCommand":{"continuationCommand":{"token":"more"}}}}}
                ]}}
              ]}}}}]
            }}}""".trimIndent(),
        ).jsonObject

        val page = parsePublicPlaylistPage(payload, "PLtest", isContinuation = false)

        assertEquals(1, page.loadedEntries)
        assertEquals("p4QqMKe3rwY", page.songs.single().key)
        assertEquals("Artist", page.songs.single().authors?.single()?.name)
        assertEquals("5:20", page.songs.single().durationText)
        assertEquals("more", page.continuation)
        assertEquals("guest-context", page.visitorData)
    }

    @Test
    fun `terminal WEB page counts unavailable rows and ignores unrelated appended shelves`() {
        val payload = Json.parseToJsonElement(
            """{"onResponseReceivedActions":[
              {"appendContinuationItemsAction":{"targetId":"unrelated","continuationItems":[{}]}},
              {"appendContinuationItemsAction":{"targetId":"PLtest","continuationItems":[
                {"playlistVideoRenderer":{"videoId":"p4QqMKe3rwY","title":{"simpleText":"Visible"},
                  "navigationEndpoint":{"watchEndpoint":{"videoId":"p4QqMKe3rwY","playlistId":"PLtest"}}}},
                {"playlistVideoRenderer":{"videoId":"8HbTVEnDTAU","isPlayable":false,"title":{"simpleText":"Unavailable"}}}
              ]}}
            ]}""".trimIndent(),
        ).jsonObject

        val page = parsePublicPlaylistPage(payload, "PLtest", isContinuation = true)

        assertEquals(2, page.loadedEntries)
        assertEquals(listOf("p4QqMKe3rwY"), page.songs.map { it.key })
        assertNull(page.continuation)
        assertThrows(IllegalArgumentException::class.java) {
            parsePublicPlaylistPage(payload, "PLdifferent", isContinuation = true)
        }
    }

    @Test
    fun `playlist header keeps an exact reported count distinct from fetched rows`() {
        val subtitle = Runs(listOf(Runs.Run("175 vues • 4\u202f506 titres • 61 heures", null)))
        assertEquals(4506, PlaylistBrowseParsing.declaredPlaylistEntries(subtitle))
        val compact = Runs(listOf(Runs.Run("175 views • 4.5K songs • 61 hours", null)))
        assertNull(PlaylistBrowseParsing.declaredPlaylistEntries(compact))
    }
}
