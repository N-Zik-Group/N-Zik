package app.n_zik.innertube.commands

import java.io.IOException

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture

internal class PrivateMusicTest : CatalogueRequestFixture() {
    @Test
    fun `delayed uploads replace snapshots without replaying or counting duplicate ids`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        fun track(id: String) = PrivateTrack(action, "Song", "Song", id, null)
        val old = track("old")
        val first = track("first")
        val second = track("second")
        var reads = 0
        val rows = awaitPrivateTracks(listOf(old), 2, action::isCurrent) {
            when (++reads) {
                1 -> listOf(old)
                2 -> listOf(old, first, first)
                else -> listOf(old, first, second)
            }
        }
        assertEquals(3, reads)
        assertEquals(listOf(old, first, second), rows)
        reads = 0
        awaitPrivateTracks(rows, 1, action::isCurrent) {
            reads++
            rows
        }
        assertEquals(4, reads)
        val late = track("late")
        val refreshed = awaitPrivateTracks(emptyList(), 0, action::isCurrent) {
            reads++
            rows + late + late
        }
        assertEquals(5, reads)
        assertEquals(rows + late, refreshed)
    }

    @Test
    fun `refresh keeps distinct uploads and unidentified rows while guarding ambiguous deletion`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        val unknown = row("", "Unknown")
        respond = {
            when (requests.size) {
                1 -> account
                2 -> """{"musicShelfRenderer":{"contents":[${row("one", "A")},${row("one", "A")},
                    ${row("two", "A")},${row("one", "B")},$unknown,$unknown]}}"""
                else -> error("Unexpected request")
            }
        }
        val tracks = action.refreshedPrivateTracks(emptyList(), 0)
        assertEquals(listOf("one", "two", "one", null, null), tracks.map { it.entityId })
        assertTrue(tracks.none { it.canDelete })
        assertEquals(2, requests.size)
    }

    private val account = """{"activeAccountHeaderRenderer":{"accountName":"Channel","channelHandle":"@channel"}}"""

    private fun row(entity: String, artist: String) = """
        {"musicResponsiveListItemRenderer":{
          "flexColumns":[
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Track"}]}}},
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$artist"}]}}},
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"simpleText":"Album"}}}
          ],
          "fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"simpleText":"3:05"}}}],
          "menu":{"deletePrivatelyOwnedEntityEndpoint":{"entityId":"$entity"}}
        }}
    """

    @Test
    fun `a failed document does not replay a successful one or block the next file`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        val opened = mutableListOf<Int>()
        val outcomes = mutableListOf<Pair<Int, Boolean>>()
        action.uploadSelection(3, upload = {
            opened += it
            if (it == 1) throw IOException()
        }, completed = { index, confirmed -> outcomes += index to confirmed })
        assertEquals(listOf(0, 1, 2), opened)
        assertEquals(listOf(0 to true, 1 to false, 2 to true), outcomes)
    }

    @Test
    fun `a session switch stops the remaining documents and invalidates playback`() = runTest {
        var current = true
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { current })
        fun track(video: String) = requireNotNull(privateTrack(action, Json.parseToJsonElement("""
            {"flexColumns":[{"text":{"simpleText":"Track"}}],"playlistItemData":{"videoId":"$video"},
             "menu":{"deletePrivatelyOwnedEntityEndpoint":{"entityId":"12345678901"}}}
        """).jsonObject))
        val playable = track("abc12345678")
        assertEquals("abc12345678", playable.playbackId())
        assertEquals(null, track("").playbackId())
        val opened = mutableListOf<Int>()
        val result = runCatching {
            action.uploadSelection(2, upload = { opened += it }, completed = { _, _ -> current = false })
        }
        assertTrue(result.isFailure)
        assertEquals(listOf(0), opened)
        assertEquals(null, playable.playbackId())
    }

    @Test
    fun `details distinguish uploads while deletion uses the selected opaque entity`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        val rows = listOf(row("one", "A"), row("two", "B")).joinToString()
        respond = {
            when (requests.size) {
                1, 3 -> account
                2 -> """{"musicShelfRenderer":{"contents":[$rows]}}"""
                4 -> """{"status":"STATUS_SUCCEEDED"}"""
                else -> error("Unexpected request")
            }
        }
        val tracks = action.privateTracks()
        assertEquals(listOf("Track · A · Album · 3:05", "Track · B · Album · 3:05"), tracks.map { it.displayLabel })
        action.deletePrivateTrack(tracks.last())
        assertEquals("two", requests.last().payload().getValue("entityId").jsonPrimitive.content)
        Innertube.replaceYouTubeSession(selected.copy(dataSyncId = "other", delegated = false))
        assertTrue(runCatching { action.deletePrivateTrack(tracks.first()) }.isFailure)
        assertEquals(4, requests.size)
    }

    @Test
    fun `an untitled row still blocks a shared deletion target`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        val untitled = row("one", "B").replace("Track", "")
        respond = {
            when (requests.size) {
                1 -> account
                2 -> """{"musicShelfRenderer":{"contents":[${row("one", "A")},$untitled]}}"""
                else -> error("Unexpected request")
            }
        }
        val track = action.privateTracks().single()
        assertFalse(track.canDelete)
        assertTrue(runCatching { action.deletePrivateTrack(track) }.isFailure)
        assertEquals(2, requests.size)
    }

    @Test
    fun `identical labels or shared deletion targets across pages stay read only`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        respond = {
            when (requests.size) {
                1 -> account
                2 -> """{"musicShelfRenderer":{"contents":[${row("one", "A")}],
                    "continuations":[{"nextContinuationData":{"continuation":"page"}}]}}"""
                3 -> """{"musicShelfContinuation":{"contents":[${row("two", "A")},${row("two", "B")}]}}"""
                else -> error("Unexpected request")
            }
        }
        val tracks = action.privateTracks()
        assertEquals(3, tracks.size)
        tracks.forEach {
            assertFalse(it.canDelete)
            assertTrue(runCatching { action.deletePrivateTrack(it) }.isFailure)
        }
        assertEquals(3, requests.size)
    }

    @Test
    fun `private appends preserve order and reject loops and malformed rows`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        fun cursor(id: String) = """{"continuationItemRenderer":{"continuationEndpoint":{
            "continuationCommand":{"token":"$id"}}}}"""
        fun append(items: String) = """{"onResponseReceivedActions":[{
            "appendContinuationItemsAction":{"continuationItems":[$items]}}]}"""
        for (last in listOf(row("three", "C"), cursor("a"), "{}", """{"musicResponsiveListItemRenderer":{}}""", cursor(""))) {
            var reads = 0
            respond = {
                when (++reads) {
                    1 -> account
                    2 -> """{"musicShelfRenderer":{"contents":[${row("one", "A")},${cursor("a")}]}}"""
                    3 -> append(row("two", "B") + "," + cursor("b"))
                    4 -> append(last)
                    else -> error("Unexpected request")
                }
            }
            val result = runCatching { action.privateTracks() }
            if (last == row("three", "C")) {
                assertEquals(listOf("one", "two", "three"), result.getOrThrow().map { it.entityId })
            } else {
                assertTrue(result.isFailure)
            }
            assertEquals(4, reads)
        }
    }
}
