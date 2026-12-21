package app.n_zik.android.feature.library.artists.screen.catalog

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import app.n_zik.innertube.models.renderers.SectionListRenderer

class ArtistPlaylistContinuationTest {
    private val json = Json { explicitNulls = false }

    @Test
    fun `outer continuation belongs to the single artist playlist shelf`() {
        val section: SectionListRenderer = json.decodeFromString(
            """{
                "contents": [{"gridRenderer": {"items": []}}],
                "continuations": [{"nextContinuationData": {"continuation": "outer"}}]
            }""",
        )

        assertEquals(listOf("outer"), artistPlaylistContinuations(section, section.contents.orEmpty().single()))
    }

    @Test
    fun `one grid keeps the distinct outer continuation after its own cursors`() {
        val section: SectionListRenderer = json.decodeFromString(
            """{"contents":[{"gridRenderer":{"items":[],"continuations":[
                {"nextContinuationData":{"continuation":"grid"}}
            ]}}],"continuations":[{"nextContinuationData":{"continuation":"grid"}},
                {"nextContinuationData":{"continuation":"outer"}}]}""",
        )
        assertEquals(listOf("grid", "outer"), artistPlaylistContinuations(section, section.contents.orEmpty().single()))
    }

    @Test
    fun `inner continuation belongs to its grid in a section with multiple shelves`() {
        val section: SectionListRenderer = json.decodeFromString(
            """{
                "contents": [
                    {"gridRenderer": {"items": [], "continuations": [
                        {"nextContinuationData": {"continuation": "grid"}}
                    ]}},
                    {"musicPlaylistShelfRenderer": {"contents": []}}
                ],
                "continuations": [{"nextContinuationData": {"continuation": "outer"}}]
            }""",
        )
        val contents = section.contents.orEmpty()

        assertEquals(listOf("grid"), artistPlaylistContinuations(section, contents.first()))
        assertEquals(emptyList<String>(), artistPlaylistContinuations(section, contents.last()))
    }
}
