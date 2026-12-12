package app.n_zik.innertube

import java.io.IOException

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class YouTubePlaylistEditorTest {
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
