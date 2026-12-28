package app.n_zik.innertube

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.schabi.newpipe.extractor.services.youtube.search.filter.protobuf.SearchRequest

class ExtractorCompatibilityTest {
    @Test
    fun `generated extractor search messages round trip with the selected Wire runtime`() {
        val request = SearchRequest(2L, null, null)
        val encoded = SearchRequest.ADAPTER.encode(request)
        assertEquals(request, SearchRequest.ADAPTER.decode(encoded))
    }
}
