package app.n_zik.innertube.requests

import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ClipDetailsTest {
    @Test
    fun selectedTrackAndTranslationPreserveCueTiming() = runTest {
        val response = Json.parseToJsonElement("""
            {"captions":{"playerCaptionsTracklistRenderer":{
              "captionTracks":[
                {"languageCode":"fr","baseUrl":"https://example.org/fr"},
                {"vssId":".en","languageCode":"en","name":{"simpleText":"English"},
                 "isTranslatable":true,"baseUrl":"https://example.org/en?fmt=srv3&tlang=es"}],
              "translationLanguages":[{"languageCode":"de","languageName":{"simpleText":"Deutsch"}}]
            }}}
        """).jsonObject
        val captions = resolveClipCues("abcdefghijk", "fr", { response }, { url ->
            assertEquals("https://example.org/en?fmt=json3&tlang=de", url)
            """{"events":[{"tStartMs":321,"dDurationMs":80,"segs":[{"utf8":"Hallo"}]}]}"""
        }, { error("No default transcript") }, trackId = ".en", translation = "de")
        assertEquals(".en", captions.selected)
        assertEquals("English", captions.tracks.last().label)
        assertEquals(mapOf("de" to "Deutsch"), captions.translations)
        assertEquals(listOf(ClipCue(321, 80, "Hallo")), captions.cues)
    }

    @Test
    fun explicitUnavailableTrackNeverReturnsTheDefaultTranscript() = runTest {
        val result = runCatching {
            resolveClipCues("abcdefghijk", "fr", { Json.parseToJsonElement("{}").jsonObject },
                { error("No track") }, { listOf(ClipCue(0, 1, "wrong")) }, trackId = ".fr")
        }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `signed out clips can use an iOS caption track without duplicating fmt`() = runTest {
        val calls = mutableListOf<YouTubeClient>()
        val cues = resolveClipCues("abcdefghijk", "en-US", { client ->
            calls += client
            val body = if (client == YouTubeClient.WEB) "{}" else """
                {"captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[
                    {"languageCode":"en","baseUrl":"https://example.org/c?fmt=srv3&lang=en"}
                ]}}}
            """
            Json.parseToJsonElement(body).jsonObject
        }, { url ->
            assertEquals("https://example.org/c?fmt=json3&lang=en", url)
            """{"events":[{"tStartMs":1,"dDurationMs":20,"segs":[{"utf8":"line"}]}]}"""
        }, { error("Unexpected transcript request") })
        assertEquals(listOf(YouTubeClient.WEB, YouTubeClient.IOS), calls)
        assertEquals(listOf(ClipCue(1, 20, "line")), cues.cues)
    }

    @Test
    fun `transcript fallback uses web rather than the music client`() = runTest {
        val lines = listOf(ClipCue(10, 5, "line"))
        val result = resolveClipCues("abcdefghijk", "fr", { Json.parseToJsonElement("{}").jsonObject },
            { error("No timed text") }, { client ->
                assertEquals(YouTubeClient.WEB, client)
                lines
            })
        assertEquals(lines, result.cues)
    }

    @Test
    fun `public comments follow thread order and ignore reply or recommendation continuations`() {
        val page = Json.parseToJsonElement(
            """
            {
              "onResponseReceivedEndpoints": [
                {"reloadContinuationItemsCommand":{"targetId":"comments-section","continuationItems":[
                  {"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{"commentId":"two"}}}},
                  {"commentThreadRenderer":{"comment":{"commentRenderer":{
                    "commentId":"one","authorThumbnail":{"thumbnails":[{"url":"https://example.org/a"}]},"authorText":{"simpleText":"A"},"contentText":{"runs":[{"text":"Hello"}]}
                  }}}},
                  {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"more"}}}}
                ]}},
                {"appendContinuationItemsAction":{"targetId":"comment-replies-item-one","continuationItems":[
                  {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"wrong"}}}}
                ]}}
              ],
              "frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"payload":{"commentEntityPayload":{
                "properties":{"commentId":"two","content":{"content":"World"}},"author":{"displayName":"B","avatarThumbnailUrl":"https://example.org/b"}
              }}}]}}
            }
            """.trimIndent(),
        ).jsonObject
        val comments = parseClipComments("abcdefghijk", page)
        assertEquals("more", comments.continuation)
        assertEquals(listOf(ClipComment("two", "B", "World", "https://example.org/b"),
            ClipComment("one", "A", "Hello", "https://example.org/a")), comments.entries)
        assertFalse(comments.disabled)
    }

    @Test
    fun `disabled comments are distinct from an empty list`() {
        val page = Json.parseToJsonElement(
            """{"onResponseReceivedEndpoints":[{"reloadContinuationItemsCommand":{"continuationItems":[{"messageRenderer":{"text":{"simpleText":"Comments are turned off."}}}]}}]}""",
        ).jsonObject
        assertTrue(parseClipComments("abcdefghijk", page).disabled)
        val empty = Json.parseToJsonElement(
            """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"targetId":"comments-section","continuationItems":[]}}]}""",
        ).jsonObject
        assertFalse(parseClipComments("abcdefghijk", empty).disabled)
        assertTrue(parseClipComments("abcdefghijk", empty).entries.isEmpty())
    }

    @Test
    fun `unknown watch and continuation shapes trigger retry instead of empty or disabled`() {
        val unknown = Json.parseToJsonElement("""{"responseContext":{}}""").jsonObject
        assertThrows(IllegalStateException::class.java) { parseClipWatch("abcdefghijk", unknown) }
        assertThrows(IllegalStateException::class.java) { parseClipComments("abcdefghijk", unknown) }
        val message = Json.parseToJsonElement(
            """{"onResponseReceivedEndpoints":[{"reloadContinuationItemsCommand":{"continuationItems":[
                {"messageRenderer":{"text":{"simpleText":"Try again later"}}}
            ]}}]}""",
        ).jsonObject
        assertThrows(IllegalStateException::class.java) { parseClipComments("abcdefghijk", message) }
    }

    @Test
    fun `timed captions preserve word spacing and skip invalid offsets`() {
        val cues = parseTimedText(Json.parseToJsonElement(
            """
            {"events":[
              {"tStartMs":100,"dDurationMs":200,"segs":[{"utf8":"Hello"},{"utf8":" "},{"utf8":"there"}]},
              {"tStartMs":-10,"segs":[{"utf8":"invalid"}]},
              {"tStartMs":500,"segs":[{"utf8":" "}]}
            ]}
            """.trimIndent(),
        ))
        assertEquals(listOf(ClipCue(100, 200, "Hello there")), cues)
    }
}
