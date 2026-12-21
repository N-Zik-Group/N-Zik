package app.n_zik.innertube.browse

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.requests.library.LibraryContinuationPage
import app.n_zik.innertube.requests.library.LibraryPage

class InnertubeLibraryPageTest {
    private val json = Json {
        explicitNulls = false
        ignoreUnknownKeys = true
    }

    @Test
    fun `missing library shelf returns null only for strict first pages`() {
        val response = json.decodeFromString<BrowseResponse>("{}")

        assertNull(parseLibraryFirstPage(response, tabIndex = 0, requireLibraryRenderer = true))
        assertEquals(
            LibraryPage(emptyList(), null),
            parseLibraryFirstPage(response, tabIndex = 0, requireLibraryRenderer = false),
        )
    }

    @Test
    fun `strict continuation rejects conflicting tokens while legacy keeps the renderer token`() {
        val response = json.decodeFromString<BrowseResponse>(
            """
            {"continuationContents":{"musicShelfContinuation":{
                "contents":[{"continuationItemRenderer":{"continuationEndpoint":{
                    "continuationCommand":{"token":"inline"}
                }}}],
                "continuations":[{"nextContinuationData":{"continuation":"legacy"}}]
            }}}
            """.trimIndent(),
        )

        val error = assertThrows(IllegalArgumentException::class.java) {
            parseLibraryContinuationPage(response, requireLibraryRenderer = true)
        }
        assertEquals("Conflicting library continuation tokens", error.message)
        assertEquals(
            LibraryContinuationPage(emptyList(), "legacy"),
            parseLibraryContinuationPage(response, requireLibraryRenderer = false),
        )
    }
}
