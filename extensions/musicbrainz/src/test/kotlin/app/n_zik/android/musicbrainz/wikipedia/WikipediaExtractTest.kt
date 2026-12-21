package app.n_zik.android.musicbrainz.wikipedia

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class WikipediaExtractTest {
    @Test
    fun `uses the redirected title and normalizes the extract`() {
        val extract = parseWikipediaExtract(
            """{"query":{"pages":{"123":{"title":"Redirected Artist","extract":"A short bio.\nFrom Wikipedia"}}}}""",
        )

        assertEquals("A short bio.", extract?.info)
        assertEquals("https://en.wikipedia.org/wiki/Redirected_Artist", extract?.url)
    }

    @Test
    fun `omits missing pages and pages without an extract`() {
        assertNull(parseWikipediaExtract("""{"query":{"pages":{"-1":{"title":"Missing","missing":""}}}}"""))
        assertNull(parseWikipediaExtract("""{"query":{"pages":{"1":{"title":"No Introduction"}}}}"""))
    }

    @Test
    fun `strips the channel suffix and encodes the query`() {
        assertEquals(
            "https://en.wikipedia.org/w/api.php?action=query&titles=A%26B&prop=extracts&exintro&explaintext&format=json&redirects=true",
            wikipediaExtractUrl("A&B - Topic"),
        )
    }
}
