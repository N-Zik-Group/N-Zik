package app.n_zik.innertube

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.schabi.newpipe.extractor.services.youtube.search.filter.protobuf.SearchRequest
import org.schabi.newpipe.extractor.utils.JavaScript

class ExtractorCompatibilityTest {
    @Test
    fun `extractor evaluates local functions with the selected Rhino runtime`() {
        val script = "function formatTitle(artist, title) { return artist + ' - ' + title; }"
        assertEquals("Artist - Track", JavaScript.run(script, "formatTitle", "Artist", "Track"))
    }

    @Test
    fun `generated extractor search messages round trip with the selected Wire runtime`() {
        val request = SearchRequest(2L, null, null)
        val encoded = SearchRequest.ADAPTER.encode(request)
        assertEquals(request, SearchRequest.ADAPTER.decode(encoded))
    }
}
