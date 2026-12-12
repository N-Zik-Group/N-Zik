package app.n_zik.android.themed.n_zik.screen.artist

import app.n_zik.innertube.models.SectionListRenderer
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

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

        assertEquals("outer", artistPlaylistContinuation(section, section.contents.orEmpty().single()))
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

        assertEquals("grid", artistPlaylistContinuation(section, contents.first()))
        assertNull(artistPlaylistContinuation(section, contents.last()))
    }
}
