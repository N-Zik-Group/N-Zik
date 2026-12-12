package app.n_zik.innertube.requests

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SearchSuggestionsTest {
    private val page = Json.parseToJsonElement("""
        {"contents":[{"searchSuggestionsSectionRenderer":{"contents":[
          {"searchSuggestionRenderer":{"suggestion":{"simpleText":"Suggested"}}},
          {"searchSuggestionRenderer":{"icon":{"iconType":"HISTORY"},"suggestion":{"simpleText":"First"}}},
          {"historySuggestionRenderer":{"suggestion":{"runs":[{"text":" first "}]},
              "serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"one"}}}},
          {"searchSuggestionRenderer":{"navigationEndpoint":{"searchEndpoint":{"query":"Second"}},
              "button":{"defaultServiceEndpoint":{"feedbackEndpoint":{"feedbackToken":"two"}}}}},
          {"searchSuggestionRenderer":{"icon":{"iconType":"SEARCH_HISTORY"},"suggestion":{"simpleText":"Third"}}}
        ]}}]}
    """).jsonObject
    private val empty = Json.parseToJsonElement("""{"contents":[]}""").jsonObject

    @Test
    fun `modern searches take precedence and ordinary suggestions stay out of remote history`() = runTest {
        val sent = mutableListOf<String>()
        val snapshot = loadSearchHistory({ true }, { page }) { sent += it }
        assertEquals(listOf("first", "Second", "Third"), snapshot.queries)
        assertFalse(snapshot.canRemove("Third"))
        assertTrue(runCatching { snapshot.removeQuery("Third") }.isFailure)
        snapshot.removeQuery("Second")
        assertTrue(runCatching { snapshot.removeQuery("Second") }.isFailure)
        assertEquals(listOf("two"), sent)
    }

    @Test
    fun `clear sends each token once even when YouTube repeats a page`() = runTest {
        var reads = 0
        val sent = mutableListOf<String>()
        val history = loadSearchHistory({ true }, { if (++reads <= 2) page else empty }) { sent += it }
        history.clear()
        assertEquals(listOf("one", "two"), sent)
        assertEquals(3, reads)
    }

    @Test
    fun `clear rejects an ambiguous batch before sending any token on that page`() = runTest {
        val duplicate = Json.parseToJsonElement(page.toString().replace("two", "one")).jsonObject
        for (initial in listOf(true, false)) {
            var reads = 0
            val sent = mutableListOf<String>()
            val history = loadSearchHistory({ true }, { if (initial || reads++ > 0) duplicate else page }) { sent += it }
            assertTrue(runCatching { history.clear() }.isFailure)
            assertEquals(if (initial) emptyList() else listOf("one", "two"), sent)
        }
    }

    @Test
    fun `clear stops on stale pages or a network interruption and never repeats feedback`() = runTest {
        for (interrupted in listOf(true, false)) {
            val sent = mutableListOf<String>()
            val history = loadSearchHistory({ true }, { page }) {
                sent += it
                if (interrupted) error("Disconnected")
            }
            repeat(2) { assertTrue(runCatching { history.clear() }.isFailure) }
            assertEquals(if (interrupted) listOf("one") else listOf("one", "two"), sent)
        }
    }

    @Test
    fun `revoking consent rejects a pending read and a channel switch interrupts deletion`() = runTest {
        var current = false
        var reads = 0
        val sent = mutableListOf<String>()
        suspend fun load() = loadSearchHistory({ current }, {
            reads++
            page
        }) {
            sent += it
            current = false
        }
        assertTrue(runCatching { load() }.isFailure)
        assertEquals(0, reads)
        current = true
        val snapshot = load()
        assertTrue(runCatching { snapshot.clear() }.isFailure)
        assertEquals(listOf("one"), sent)
        assertEquals(1, reads)
        current = true
        assertTrue(runCatching {
            loadSearchHistory({ current }, { page.also { current = false } }) { sent += it }
        }.isFailure)
        assertEquals(listOf("one"), sent)
    }
}
