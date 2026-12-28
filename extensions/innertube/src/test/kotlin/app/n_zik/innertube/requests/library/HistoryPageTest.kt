package app.n_zik.innertube.requests.library

import java.io.IOException

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HistoryPageTest {
    private fun payload(json: String) = Json.parseToJsonElement(json).jsonObject

    private fun cursor(token: String) =
        """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$token"}}}}"""

    private fun row(token: String, icon: String = "REMOVE_FROM_HISTORY") = """
        {"musicResponsiveListItemRenderer":{
          "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Track"}]}}}],
          "playlistItemData":{"videoId":"same-song"},
          "menu":{"menuRenderer":{"items":[{"menuServiceItemRenderer":{
            "icon":{"iconType":"$icon"},"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"$token"}}
          }}]}}
        }}
    """

    private fun first(vararg rows: String) = payload("""
        {"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{
            "sectionListRenderer":{"contents":[{"musicShelfRenderer":{
                "title":{"runs":[{"text":"Today"}]},"contents":[${rows.joinToString()}]
            }}]}
        }}}]}}}
    """)

    @Test
    fun `malformed music rows mark valid siblings incomplete and prevent removal`() = runTest {
        for (renderer in listOf("musicResponsiveListItemRenderer", "musicTwoRowItemRenderer")) {
            val page = collectHistory({ true }, { error("Unexpected feedback") }) {
                first(row("valid"), """{"$renderer":{}}""")
            }
            assertFalse(page.complete)
            assertFalse(page.canRemove(page.sections.single().events.single()))
        }
    }

    @Test
    fun `nested shelves inherit dates and preserve each play position`() = runTest {
        val page = collectHistory({ true }, { error("Unexpected feedback") }) {
            first(
                row("first"),
                """{"musicShelfRenderer":{"title":{"runs":[{"text":"Yesterday"}]},"contents":[${row("second")}]}}""",
                """{"musicShelfRenderer":{"contents":[${row("third")}]}}""",
            )
        }
        assertTrue(page.complete)
        assertEquals(listOf("Today", "Yesterday"), page.sections.map { it.title })
        assertEquals(listOf(0, 2), page.sections.first().events.map { it.position })
        assertEquals(1, page.sections.last().events.single().position)
        assertTrue(page.sections.flatMap { it.events }.all(page::canRemove))
    }

    @Test
    fun `all branches retain their date and shared cursors load once without losing duplicate plays`() = runTest {
        val reads = mutableListOf<String?>()
        val writes = mutableListOf<String>()
        val page = collectHistory({ true }, { writes.add(it) }) { token ->
            reads.add(token)
            when (token) {
                null -> first(row("one"), cursor("a"), cursor("b"))
                "a" -> payload("""{"continuationContents":{"musicShelfContinuation":{
                    "contents":[${row("two")}],"continuations":[{"nextContinuationData":{"continuation":"shared"}}]
                }}}""")
                "b" -> payload("""{"onResponseReceivedEndpoints":[{"reloadContinuationItemsCommand":{
                    "continuationItems":[${row("ignored", "LIKE")},${cursor("shared")}]
                }}]}""")
                "shared" -> payload("""{"onResponseReceivedCommands":[{"appendContinuationItemsCommand":{
                    "continuationItems":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Video"}]},
                    "navigationEndpoint":{"watchEndpoint":{"videoId":"other"}}}}]
                }}]}""")
                else -> error("Unexpected cursor")
            }
        }
        assertTrue(page.complete)
        assertEquals(4, reads.size)
        assertEquals("Today", page.sections.single().title)
        val events = page.sections.single().events
        assertEquals(4, events.size)
        assertEquals(3, events.count { it.song.key == "same-song" })
        assertEquals(2, events.count(page::canRemove))
        page.removeConfirmed(events[1])
        assertTrue(runCatching { page.removeConfirmed(events[1]) }.isFailure)
        assertEquals(listOf("two"), writes)
    }

    @Test
    fun `cycle and interrupted branch report partial results while remaining siblings still load`() = runTest {
        val reads = mutableListOf<String?>()
        val page = collectHistory({ true }, { error("Unexpected feedback") }) { token ->
            reads.add(token)
            when (token) {
                null -> first(row("one"), cursor("cycle"), cursor("failed"), cursor("ok"))
                "cycle" -> payload("""{"onResponseReceivedActions":[{"appendContinuationItemsAction":{
                    "continuationItems":[${cursor("cycle")}]
                }}]}""")
                "failed" -> throw IOException()
                else -> payload("""{"continuationContents":{"sectionListContinuation":{
                    "contents":[{"musicShelfRenderer":{"contents":[${row("two")}]}}]
                }}}""")
            }
        }
        assertFalse(page.complete)
        assertEquals(listOf(null, "cycle", "failed", "ok"), reads)
        assertEquals(2, page.sections.single().events.size)
    }

    @Test
    fun `identity change drops stale reads and feedback even when the song still matches`() = runTest {
        var current = true
        var sent = 0
        val page = collectHistory({ current }, { sent++ }) { first(row("one")) }
        val reads = mutableListOf<String?>()
        val stale = runCatching {
            collectHistory({ current }, { sent++ }) { token ->
                reads.add(token)
                if (token != null) current = false
                first(row("two"), cursor("next"), cursor("not-sent"))
            }
        }
        assertTrue(stale.isFailure)
        assertEquals(listOf(null, "next"), reads)
        assertTrue(runCatching { page.removeConfirmed(page.sections.single().events.single()) }.isFailure)
        assertEquals(0, sent)
    }

    @Test
    fun `ambiguous feedback is unavailable and an uncertain post cannot be repeated`() = runTest {
        var sent = 0
        val page = collectHistory({ true }, { sent++; throw IOException() }) {
            first(row("same"), row("same"), row(""), row("unique"))
        }
        val events = page.sections.single().events
        assertEquals(listOf(events.last()), events.filter(page::canRemove))
        repeat(2) { assertTrue(runCatching { page.removeConfirmed(events.last()) }.isFailure) }
        assertEquals(1, sent)
    }

    @Test
    fun `a toggle with conflicting targets stays readable without granting feedback`() = runTest {
        val toggle = row("one").replace("menuServiceItemRenderer", "toggleMenuServiceItemRenderer")
            .replace("\"serviceEndpoint\"", """"toggledServiceEndpoint":{"feedbackEndpoint":{"feedbackToken":"two"}},"defaultServiceEndpoint"""")
        val sent = mutableListOf<String>()
        val page = collectHistory({ true }, { sent += it }) { first(toggle, row("two")) }
        assertTrue(page.complete)
        assertEquals(2, page.sections.single().events.size)
        for (event in page.sections.single().events) {
            assertFalse(page.canRemove(event))
            assertTrue(runCatching { page.removeConfirmed(event) }.isFailure)
        }
        assertTrue(sent.isEmpty())
    }
}
