package app.n_zik.innertube

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class InnertubeSearchLoginTest : CatalogueRequestFixture() {
    @Test
    fun `search delegates enabled login and forces guest mode when disabled`() {
        assertNull(searchSetLogin(true))
        assertEquals(false, searchSetLogin(false))
    }

    @Test
    fun `ordinary search rejects a stale first page continuation or suggestion even if consent returns`() = runTest {
        Innertube.replaceYouTubeSession(selected.copy(delegated = false))
        Innertube.useLoginForSearch = true
        respond = {
            Innertube.useLoginForSearch = false
            Innertube.useLoginForSearch = true
            "{}"
        }
        assertTrue(runCatching { Innertube.search(query = "query") }.isFailure)
        assertTrue(runCatching { Innertube.search(continuation = "cursor") }.isFailure)
        assertTrue(runCatching { Innertube.getSearchSuggestions("query") }.isFailure)
        assertEquals(3, requests.size)
    }
}
