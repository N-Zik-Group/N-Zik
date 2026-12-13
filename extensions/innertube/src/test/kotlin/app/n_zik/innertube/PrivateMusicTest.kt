package app.n_zik.innertube

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class PrivateMusicTest : CatalogueRequestFixture() {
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
}
