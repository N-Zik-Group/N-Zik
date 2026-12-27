package app.n_zik.innertube.commands

import java.io.IOException

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture

internal class YouTubePlaylistEditorTest : CatalogueRequestFixture() {
    @Test
    fun `whole and selected copies must fit without truncation`() {
        assertTrue(fitsPlaylistCopy(4998, 2))
        assertTrue(!fitsPlaylistCopy(4998, 3))
        assertTrue(!fitsPlaylistCopy(5000, 1))
        assertTrue(!fitsPlaylistCopy(1, Int.MAX_VALUE))
    }

    private val account = """{"activeAccountHeaderRenderer":{"accountName":"Channel","channelHandle":"@channel"}}"""

    private fun playlist(ids: List<String>): String {
        val rows = ids.joinToString { id ->
            """{"musicResponsiveListItemRenderer":{
                "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Track"}]}}}],
                "playlistItemData":{"videoId":"12345678901","playlistSetVideoId":"$id"}}}"""
        }
        return """{"contents":{"twoColumnBrowseResultsRenderer":{
            "tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                {"musicEditablePlaylistDetailHeaderRenderer":{"editHeader":{},"header":{
                    "musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Playlist"}]},"subtitle":{}}}}}
            ]}}}}],
            "secondaryContents":{"sectionListRenderer":{"contents":[{"musicPlaylistShelfRenderer":{"contents":[$rows]}}]}}
        }}}"""
    }

    @Test
    fun `one removal sends only the selected occurrences and preserves the third duplicate`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        val removed = mutableListOf<String>()
        respond = { request ->
            when {
                "account" in request.url.encodedPath -> account
                request.url.encodedPath.endsWith("/browse") -> playlist(listOf("one", "two", "three") - removed.toSet())
                else -> {
                    removed += request.payload().getValue("actions").jsonArray.map {
                        it.jsonObject.getValue("setVideoId").jsonPrimitive.content
                    }
                    """{"status":"STATUS_SUCCEEDED"}"""
                }
            }
        }
        val editor = YtMusic.openPlaylistEditor(action, "PLsource")
        editor.remove(setOf(2, 0))
        assertEquals(listOf("one", "three"), removed)
        assertTrue(runCatching { editor.remove(setOf(0)) }.isFailure)
        assertTrue(requests.all { it.header("X-Goog-PageId") == selected.dataSyncId })
    }

    @Test
    fun `copy keeps identical video ids and stops after the first missing acknowledgement`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        val added = mutableListOf<String>()
        respond = { request ->
            when {
                "account" in request.url.encodedPath -> account
                request.url.encodedPath.endsWith("/browse") -> {
                    val id = request.payload().getValue("browseId").jsonPrimitive.content
                    if (id == "VLPLsource") playlist(listOf("a", "b", "c"))
                    else playlist(added.indices.map { "copy$it" })
                }
                else -> {
                    val edit = request.payload().getValue("actions").jsonArray.single().jsonObject
                    added += edit.getValue("addedVideoId").jsonPrimitive.content
                    if (added.size == 1) """{"status":"STATUS_SUCCEEDED"}""" else "{}"
                }
            }
        }
        val source = YtMusic.openPlaylistEditor(action, "PLsource")
        val destination = YtMusic.openPlaylistEditor(action, "PLdestination")
        repeat(2) { assertTrue(runCatching { destination.copyFrom(source, setOf(0, 1, 2)) }.isFailure) }
        assertEquals(listOf("12345678901", "12345678901"), added)
    }

    @Test
    fun `every small selection produces the exact moves of a sequential reorder`() {
        for (size in 1..8) {
            val ids = List(size) { "occurrence-$it" }
            for (mask in 1 until (1 shl size)) {
                val selected = ids.indices.filter { (mask and (1 shl it)) != 0 }
                val unselected = ids.filterIndexed { index, _ -> index !in selected }
                for (target in 0..unselected.size) {
                    val current = ids.toMutableList()
                    val expected = mutableListOf<Pair<String, String?>>()
                    var successor = unselected.getOrNull(target)
                    for (index in selected.asReversed()) {
                        val item = ids[index]
                        if (current.getOrNull(current.indexOf(item) + 1) != successor) {
                            expected.add(item to successor)
                            current.remove(item)
                            current.add(successor?.let(current::indexOf) ?: current.size, item)
                        }
                        successor = item
                    }
                    assertEquals(expected, playlistMoves(ids, selected.reversed().toSet(), target))
                }
            }
        }
    }

    @Test
    fun `noncontiguous selections keep source order at the start middle and end`() {
        val ids = listOf("first", "copy-a", "middle", "copy-b", "last")
        for (target in 0..3) {
            val actual = ids.toMutableList()
            playlistMoves(ids, setOf(3, 1), target).forEach { (item, successor) ->
                assertTrue(actual.remove(item))
                actual.add(successor?.let(actual::indexOf) ?: actual.size, item)
            }
            val expected = mutableListOf("first", "middle", "last")
            expected.addAll(target, listOf("copy-a", "copy-b"))
            assertEquals(expected, actual)
        }
        assertTrue(playlistMoves(ids, setOf(1, 2), 1).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { playlistMoves(ids, setOf(1, 3), 4) }
        assertThrows(IllegalArgumentException::class.java) { playlistMoves(ids, emptySet(), 1) }
    }

    @Test
    fun `an occurrence moves before the successor remaining after removal including the last position`() {
        val ids = listOf("duplicate-one", "second", "duplicate-two", "last")
        assertEquals("duplicate-one" to "last", playlistMove(ids, 0, 2))
        assertEquals("duplicate-two" to "duplicate-one", playlistMove(ids, 2, 0))
        assertEquals("second" to null, playlistMove(ids, 1, 3))
        assertThrows(IllegalArgumentException::class.java) { playlistMove(ids, 2, 2) }
        assertThrows(IllegalArgumentException::class.java) { playlistMove(ids, 0, 4) }
        assertThrows(IllegalArgumentException::class.java) { playlistMove(listOf("a", null), 1, 0) }
        assertThrows(IllegalArgumentException::class.java) { playlistMove(listOf("a", "a"), 1, 0) }
    }

    @Test
    fun `a switch or stale order during verification prevents the post`() = runTest {
        var current = true
        var sent = 0
        val switched = runCatching {
            PlaylistSubmission { current }.run({ current = false }) { sent++; buildJsonObject {} }
        }
        val reordered = runCatching {
            PlaylistSubmission { true }.run({ error("order changed") }) { sent++; buildJsonObject {} }
        }
        assertTrue(switched.isFailure && reordered.isFailure)
        assertEquals(0, sent)
    }

    @Test
    fun `only cover updates accept a header without a status and rejection always wins`() {
        for (key in listOf("newHeader", "header")) {
            val header = buildJsonObject { put(key, buildJsonObject { put("title", "Playlist") }) }
            YouTubePublicationCommands.validatePlaylistEdit(header, cover = true)
            assertThrows(IllegalStateException::class.java) { YouTubePublicationCommands.validatePlaylistEdit(header) }
            val failed = buildJsonObject { put(key, header.getValue(key)); put("status", "STATUS_FAILED") }
            assertThrows(IllegalStateException::class.java) {
                YouTubePublicationCommands.validatePlaylistEdit(failed, cover = true)
            }
        }
    }

    @Test
    fun `one snapshot can post once even when confirmation is lost or rejected`() = runTest {
        for (outcome in listOf("STATUS_SUCCEEDED", "STATUS_FAILED", "timeout", "missing")) {
            val submission = PlaylistSubmission { true }
            var sent = 0
            suspend fun edit() = runCatching {
                submission.run({}) {
                    sent++
                    if (outcome == "timeout") throw IOException()
                    buildJsonObject { if (outcome != "missing") put("status", outcome) }
                }
            }
            assertEquals(outcome == "STATUS_SUCCEEDED", edit().isSuccess)
            assertTrue(edit().isFailure)
            assertEquals(1, sent)
        }
    }
}
