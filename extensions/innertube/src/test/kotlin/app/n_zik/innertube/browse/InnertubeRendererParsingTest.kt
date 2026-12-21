package app.n_zik.innertube.browse

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.Innertube.toMood
import app.n_zik.innertube.models.renderers.MusicNavigationButtonRenderer
import app.n_zik.innertube.models.responses.PlaylistPanelVideoRenderer
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.renderers.SectionListRenderer.Header.ChipCloudRenderer.Chip

class InnertubeRendererParsingTest {
    private val json = Json { explicitNulls = false }

    @Test
    fun `home chip keeps both browse endpoints and skips a close chip without a title`() {
        val filter = json.decodeFromString<Chip>(
            """
            {"chipCloudChipRenderer":{
              "text":{"runs":[{"text":"Focus"},{"text":"Unused label run"}]},
              "navigationEndpoint":{"browseEndpoint":{"browseId":"filter","params":"select"}},
              "onDeselectedCommand":{"browseEndpoint":{"browseId":"home","params":"reset"}}
            }}
            """.trimIndent(),
        )
        val close = json.decodeFromString<Chip>("""{"chipCloudChipRenderer":{}}""")

        val item = requireNotNull(Innertube.Chip.fromChipCloudChipRenderer(filter))
        assertEquals("Focus", item.title)
        assertEquals("filter", item.endpoint?.browseId)
        assertEquals("select", item.endpoint?.params)
        assertEquals("home", item.deselectEndpoint?.browseId)
        assertEquals("reset", item.deselectEndpoint?.params)
        assertNull(Innertube.Chip.fromChipCloudChipRenderer(close))

        val textOnly = filter.copy(
            chipCloudChipRenderer = filter.chipCloudChipRenderer.copy(
                navigationEndpoint = null,
                onDeselectedCommand = null,
            ),
        )
        assertEquals(Innertube.Chip("Focus", null, null), Innertube.Chip.fromChipCloudChipRenderer(textOnly))
    }

    @Test
    fun `queue song keeps ordered artists first album explicit badge and tallest thumbnail`() {
        val renderer = json.decodeFromString<PlaylistPanelVideoRenderer>(
            """
            {
              "title":{"runs":[{"text":"Track"},{"text":" title"}]},
              "longBylineText":{"runs":[
                ${browseRun("First artist", "artist-1", "ARTIST")},
                {"text":" • "},
                ${browseRun("First album", "album-1", "ALBUM")},
                ${browseRun("Second artist", "artist-2", "ARTIST")},
                ${browseRun("Other album", "album-2", "ALBUM")}
              ]},
              "lengthText":{"runs":[{"text":"4:12"}]},
              "navigationEndpoint":{"watchEndpoint":{"videoId":"track"}},
              "badges":[
                {"musicInlineBadgeRenderer":{"icon":{"iconType":"OTHER_BADGE"}}},
                {"musicInlineBadgeRenderer":{"icon":{"iconType":"MUSIC_EXPLICIT_BADGE"}}}
              ],
              "thumbnail":{"thumbnails":[
                {"url":"wider","width":400,"height":120},
                {"url":"taller","width":120,"height":240},
                {"url":"unknown-height","width":1000}
              ]}
            }
            """.trimIndent(),
        )

        val song = Innertube.SongItem.parse(renderer)

        assertEquals("track", song.key)
        assertEquals("Track title", song.title)
        assertEquals(listOf("First artist", "Second artist"), song.authors?.map { it.name })
        assertEquals(listOf("artist-1", "artist-2"), song.authors?.map { it.endpoint?.browseId })
        assertEquals("First album", song.album?.name)
        assertEquals("album-1", song.album?.endpoint?.browseId)
        assertEquals("4:12", song.durationText)
        assertEquals("taller", song.thumbnail?.url)
        assertTrue(song.explicit)
    }

    @Test
    fun `queue song defaults optional fields and requires a video id`() {
        val renderer = json.decodeFromString<PlaylistPanelVideoRenderer>(
            """
            {
              "navigationEndpoint":{"watchEndpoint":{"videoId":"track"}},
              "badges":[{"musicInlineBadgeRenderer":{"icon":{"iconType":"OTHER_BADGE"}}}]
            }
            """.trimIndent(),
        )

        val song = Innertube.SongItem.parse(renderer)

        assertEquals("", song.title)
        assertTrue(requireNotNull(song.authors).isEmpty())
        assertNull(song.album)
        assertNull(song.durationText)
        assertNull(song.thumbnail)
        assertFalse(song.explicit)
        val navigation = requireNotNull(renderer.navigationEndpoint)
        val watchWithoutId = requireNotNull(navigation.watchEndpoint).copy(videoId = null)
        assertThrows(IllegalArgumentException::class.java) {
            Innertube.SongItem.parse(renderer.copy(navigationEndpoint = navigation.copy(watchEndpoint = watchWithoutId)))
        }
    }

    @Test
    fun `explore mood accepts a zero stripe and requires a label stripe and browse endpoint`() {
        val renderer = json.decodeFromString<MusicNavigationButtonRenderer>(
            """
            {
              "buttonText":{"runs":[{"text":"Chill"},{"text":"Unused label run"}]},
              "solid":{"leftStripeColor":0},
              "clickCommand":{"browseEndpoint":{"browseId":"mood","params":"browse"}}
            }
            """.trimIndent(),
        )

        val mood = requireNotNull(renderer.toMood())
        assertEquals("Chill", mood.title)
        assertEquals(0L, mood.stripeColor)
        assertEquals("mood", mood.endpoint.browseId)
        assertEquals("browse", mood.endpoint.params)
        assertNull(renderer.copy(buttonText = Runs()).toMood())
        assertNull(renderer.copy(solid = null).toMood())
        assertNull(renderer.copy(clickCommand = renderer.clickCommand.copy(browseEndpoint = null)).toMood())
    }

    private fun browseRun(text: String, id: String, type: String) = """
        {"text":"$text","navigationEndpoint":{"browseEndpoint":{
          "browseId":"$id",
          "browseEndpointContextSupportedConfigs":{
            "browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_$type"}
          }
        }}}
        """.trimIndent()
}
