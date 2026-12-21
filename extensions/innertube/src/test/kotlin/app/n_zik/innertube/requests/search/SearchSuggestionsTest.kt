package app.n_zik.innertube.requests.search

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
        val snapshot = loadSearchHistory({ true }, { if (sent.isEmpty()) page else empty }) { sent += it }
        assertEquals(listOf("first", "Second", "Third"), snapshot.queries)
        assertFalse(snapshot.canRemove("Third"))
        assertTrue(runCatching { snapshot.removeQuery("Third") }.isFailure)
        assertTrue(snapshot.removeQuery("Second").queries.isEmpty())
        assertTrue(runCatching { snapshot.removeQuery("Second") }.isFailure)
        assertEquals(listOf("two"), sent)
    }

    private fun section(row: String) = Json.parseToJsonElement(
        """{"contents":[{"searchSuggestionsSectionRenderer":{"contents":[$row]}}]}"""
    ).jsonObject

    private fun music(title: String) = section("""
        {"musicResponsiveListItemRenderer":{"flexColumns":[
          {"musicResponsiveListItemFlexColumnRenderer":{"text":$title}}
        ]}}
    """)

    @Test
    fun `explicitly empty sections and ordinary suggestions finish without history`() = runTest {
        val ordinary = section("""{"searchSuggestionRenderer":{"suggestion":{"simpleText":"Suggested"}}}""")
        for (response in listOf(empty, section(""), ordinary, music("""{"runs":[{"text":"Track"}]}"""))) {
            val history = loadSearchHistory({ true }, { response }) { error("Unexpected feedback") }
            assertTrue(history.queries.isEmpty())
            history.clear()
        }
    }

    @Test
    fun `unknown pages and broken history rows fail before and after feedback without resubmission`() = runTest {
        val invalid = listOf(
            Json.parseToJsonElement("""{"other":[]}""").jsonObject,
            Json.parseToJsonElement("""{"contents":[{}]}""").jsonObject,
            section("""{"unknownRenderer":{}}"""),
            music("""{"simpleText":42}"""),
            music("""{"runs":[{"text":"Track"},{"text":false}]}"""),
            section("""{"searchSuggestionRenderer":{"suggestion":{"simpleText":"Legacy"},
                "serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":42}}}}"""),
            section("""{"searchSuggestionRenderer":{"suggestion":{"simpleText":"Legacy"},
                "serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":" "}}}}"""),
            section("""{"historySuggestionRenderer":{"suggestion":{"simpleText":42}}}"""),
            section("""{"searchSuggestionRenderer":{"icon":{"iconType":"HISTORY"}}}"""),
            section("""{"searchSuggestionRenderer":{"suggestion":{"simpleText":"OK"}}},{"historySuggestionRenderer":{}}"""),
        )
        for (response in invalid) {
            assertTrue(runCatching { loadSearchHistory({ true }, { response }) {} }.isFailure)
            for (single in listOf(false, true)) {
                val sent = mutableListOf<String>()
                var reads = 0
                val history = loadSearchHistory({ true }, { if (reads++ == 0) page else response }) { sent += it }
                repeat(2) {
                    assertTrue(runCatching { if (single) history.removeQuery("Second") else history.clear() }.isFailure)
                }
                assertEquals(if (single) listOf("two") else listOf("one", "two"), sent)
                assertEquals(2, reads)
            }
        }
    }

    @Test
    fun `a stale single removal cannot be replayed and a fresh read is allowed`() = runTest {
        val sent = mutableListOf<String>()
        val snapshot = loadSearchHistory({ true }, { page }) { sent += it }
        repeat(2) { assertTrue(runCatching { snapshot.removeQuery("Second") }.isFailure) }
        val retry = loadSearchHistory({ true }, { empty }) { sent += it }
        assertTrue(retry.queries.isEmpty())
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

    @Test
    fun `case variants with conflicting feedback stay readable and cannot be deleted`() = runTest {
        fun entry(query: String, token: String) = """{"historySuggestionRenderer":{
            "suggestion":{"simpleText":"$query"},"feedbackEndpoint":{"feedbackToken":"$token"}}}"""
        val response = section(listOf(
            entry("Jazz", "one"), entry("jazz", "two"),
            entry("ΟΣ", "three"), entry("οσ", "four"),
        ).joinToString())
        val sent = mutableListOf<String>()
        val history = loadSearchHistory({ true }, { response }) { sent += it }
        assertEquals(listOf("Jazz", "ΟΣ"), history.queries)
        assertFalse(history.canRemove("ΟΣ"))
        assertFalse(history.canRemove("Jazz"))
        assertTrue(runCatching { history.removeQuery("Jazz") }.isFailure)
        assertTrue(runCatching { history.clear() }.isFailure)
        assertTrue(sent.isEmpty())
    }
}
