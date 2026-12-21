package app.n_zik.innertube.utils

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer.FlexColumn

class PageHelperTest {
    private val json = Json { explicitNulls = false }

    @Test
    fun `extractRuns preserves order and duplicates across missing columns`() {
        val columns = json.decodeFromString<List<FlexColumn>>(
            """
            [
              {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                {"text":"B","navigationEndpoint":{"browseEndpoint":{"browseEndpointContextSupportedConfigs":{
                  "browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}}},
                {"text":"separator"},
                {"text":"A","navigationEndpoint":{"browseEndpoint":{"browseEndpointContextSupportedConfigs":{
                  "browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}}}
              ]}}},
              {},
              {"musicResponsiveListItemFlexColumnRenderer":{"text":null}},
              {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                {"text":"B","navigationEndpoint":{"browseEndpoint":{"browseEndpointContextSupportedConfigs":{
                  "browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}}}
              ]}}}
            ]
            """.trimIndent(),
        )

        assertEquals(listOf("B", "A", "B"), PageHelper.extractRuns(columns, "ARTIST").map { it.text })
    }

    @Test
    fun `watch type takes precedence even when only browse matches`() {
        val column = json.decodeFromString<FlexColumn>(
            """
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
              {"text":"Track","navigationEndpoint":{
                "watchEndpoint":{"watchEndpointMusicSupportedConfigs":{
                  "watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_ATV"}}},
                "browseEndpoint":{"browseEndpointContextSupportedConfigs":{
                  "browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}
              }}
            ]}}}
            """.trimIndent(),
        )

        assertEquals(listOf("Track"), PageHelper.extractRuns(listOf(column), "ATV").map { it.text })
        assertEquals(0, PageHelper.extractRuns(listOf(column), "ARTIST").size)
    }
}
