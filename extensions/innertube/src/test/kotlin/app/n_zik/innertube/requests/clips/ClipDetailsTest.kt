package app.n_zik.innertube.requests.clips

import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.coroutines.CancellationException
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
    fun `exact locale wins over a base language and duplicate track ids keep the first valid URL`() = runTest {
        val response = Json.parseToJsonElement("""
            {"captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[
                {"languageCode":"en-US","baseUrl":"https://example.org/us"},
                {"languageCode":"en-GB","vssId":"uk"},
                {"languageCode":"en-GB","vssId":"uk","kind":"asr","baseUrl":"https://example.org/uk?sig=a%2Bb"},
                {"languageCode":"en-GB","vssId":"uk","baseUrl":"https://example.org/duplicate"}
            ]}}}
        """).jsonObject
        val captions = resolveClipCues("abcdefghijk", "EN-gb", { response }, { url ->
            assertEquals("https://example.org/uk?sig=a%2Bb&fmt=json3", url)
            """{"events":[{"tStartMs":1,"dDurationMs":20,"segs":[{"utf8":"line"}]}]}"""
        }, { error("Unexpected transcript request") })
        assertEquals("uk", captions.selected)
        assertEquals(listOf(":en-US", "uk"), captions.tracks.map { it.id })
        assertEquals(listOf(ClipCue(1, 20, "line")), captions.cues)
    }

    @Test
    fun `cancellation stops caption retries and transcript fallback`() = runTest {
        val cancelled = CancellationException("Cancelled")
        val clients = mutableListOf<YouTubeClient>()
        val result = runCatching {
            resolveClipCues("abcdefghijk", "en", { client ->
                clients += client
                throw cancelled
            }, { error("No timed text") }, { error("No transcript") })
        }
        assertTrue(result.exceptionOrNull() === cancelled)
        assertEquals(listOf(YouTubeClient.WEB), clients)
    }

    @Test
    fun explicitUnavailableTrackNeverReturnsTheDefaultTranscript() = runTest {
        val result = runCatching {
            resolveClipCues("abcdefghijk", "fr", { Json.parseToJsonElement("{}").jsonObject },
                { error("No track") }, { listOf(ClipCue(0, 1, "wrong")) }, trackId = ".fr")
        }
        assertTrue(result.exceptionOrNull() is CaptionSelectionUnavailable)
    }

    @Test
    fun `failed requests keep their original error for an explicit translation`() = runTest {
        val failure = IllegalStateException("Transport failed")
        val result = runCatching {
            resolveClipCues("abcdefghijk", "en", { throw failure },
                { error("No track") }, { error("No default transcript") }, trackId = ".en", translation = "fr")
        }
        assertTrue(result.exceptionOrNull() === failure)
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

    private fun discussionPage(token: String?) = Json.parseToJsonElement(
        when (token) {
            null -> """
                {"contents":{"twoColumnWatchNextResults":{"results":{"results":{"contents":[
                  {"itemSectionRenderer":{"targetId":"comments-section","contents":[
                    {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"first"}}}}
                  ]}}
                ]}}}}}
            """
            "first" -> """
                {"onResponseReceivedEndpoints":[
                  {"reloadContinuationItemsCommand":{"targetId":"comments-header","continuationItems":[
                    {"commentsHeaderRenderer":{"createRenderer":{"commentSimpleboxRenderer":{"submitButton":{
                      "buttonRenderer":{"serviceEndpoint":{"createCommentEndpoint":{"createCommentParams":"create"}}}
                    }}}}}
                  ]}},
                  {"reloadContinuationItemsCommand":{"targetId":"comments-section","continuationItems":[
                    {"commentThreadRenderer":{
                      "comment":{"commentRenderer":{"commentId":"root","contentText":{"simpleText":"Hello"},
                        "actionButtons":{"commentActionButtonsRenderer":{
                          "replyButton":{"buttonRenderer":{"serviceEndpoint":{"createCommentReplyEndpoint":{"createReplyParams":"reply"}}}},
                          "likeButton":{"toggleButtonRenderer":{"defaultServiceEndpoint":{"performCommentActionEndpoint":{"action":"like"}}}}
                        }}
                      }},
                      "replies":{"commentRepliesRenderer":{"contents":[
                        {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"children"}}}}
                      ]}}
                    }}
                  ]}}
                ]}
            """
            "children" -> """
                {"onResponseReceivedActions":[
                  {"appendContinuationItemsAction":{"targetId":"comment-replies-item-root","continuationItems":[
                    {"commentRenderer":{"commentId":"child","contentText":{"simpleText":"World"}}},
                    {"continuationItemRenderer":{"button":{"buttonRenderer":{"command":{"continuationCommand":{"token":"children"}}}}}}
                  ]}}
                ]}
            """
            else -> error("Unexpected request")
        },
    ).jsonObject

    @Test
    fun `guest replies stop on repeated continuations and reject the wrong parent`() = runTest {
        val calls = mutableListOf<String?>()
        val guest = ClipDiscussion("abcdefghijk", { token -> discussionPage(token).also { calls += token } }, null)
        val root = guest.load().entries.single()
        assertFalse(guest.canPost)
        assertTrue(runCatching { guest.send(CommentAction.LIKE, root) }.isFailure)
        assertTrue(guest.hasMore("root"))
        assertTrue(runCatching { guest.load("other") }.isFailure)
        assertThrows(IllegalStateException::class.java) {
            parseClipComments("abcdefghijk", discussionPage("children"), "other")
        }
        val child = guest.load("root").entries.single()
        assertEquals("child", child.id)
        assertTrue(child.actions.isEmpty())
        assertFalse(guest.hasMore("root"))
        assertTrue(runCatching { guest.load("root") }.isFailure)
        assertEquals(listOf(null, "first", "children"), calls)
    }

    @Test
    fun `comment commands use the video and scoped tokens once`() = runTest {
        for ((kind, target) in mapOf(
            CommentAction.POST to "abcdefghijk",
            CommentAction.REPLY to "reply",
            CommentAction.LIKE to "like",
        )) {
            var calls = 0
            val discussion = ClipDiscussion("abcdefghijk", { discussionPage(it) }) { operation, id, text ->
                calls++
                assertEquals(kind, operation)
                assertEquals(target, id)
                assertEquals("body", text)
                Json.parseToJsonElement(when (kind) {
                    CommentAction.POST -> """{"actions":[{"createCommentAction":{}}]}"""
                    CommentAction.REPLY -> """{"actions":[{"createCommentReplyAction":{}}]}"""
                    else -> """{"actionResults":[{"status":"STATUS_SUCCEEDED"}]}"""
                }).jsonObject
            }
            val root = discussion.load().entries.single()
            assertTrue(runCatching { discussion.send(CommentAction.DISLIKE, root) }.isFailure)
            assertTrue(runCatching { discussion.send(CommentAction.LIKE, root.copy()) }.isFailure)
            val entry = root.takeUnless { kind == CommentAction.POST }
            discussion.send(kind, entry, " body ")
            assertTrue(runCatching { discussion.send(kind, entry, "body") }.isFailure)
            assertEquals(1, calls)
        }
    }

    @Test
    fun `missing or failed action result blocks another request until refresh`() = runTest {
        for (result in listOf("{}", """{"actionResults":[{"status":"STATUS_FAILED"}]}""", null)) {
            var calls = 0
            val discussion = ClipDiscussion("abcdefghijk", { discussionPage(it) }) { _, _, _ ->
                calls++
                Json.parseToJsonElement(result ?: error("Disconnected")).jsonObject
            }
            val root = discussion.load().entries.single()
            repeat(2) { assertTrue(runCatching { discussion.send(CommentAction.LIKE, root) }.isFailure) }
            assertEquals(1, calls)
        }
    }

    @Test
    fun `toolbar capabilities stay bound to the displayed comment and respect its active state`() {
        val page = Json.parseToJsonElement("""
            {"onResponseReceivedEndpoints":[{"reloadContinuationItemsCommand":{"targetId":"comments-section","continuationItems":[
                {"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{
                    "commentId":"root","toolbarSurfaceKey":"buttons","toolbarStateKey":"state"
                }}}}
            ]}}],"frameworkUpdates":{"entityBatchUpdate":{"mutations":[
                {"payload":{"commentEntityPayload":{"properties":{"commentId":"root","content":{"content":"Hello"}}}}},
                {"payload":{"engagementToolbarSurfaceEntityPayload":{"key":"buttons",
                    "likeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"like"}}},
                    "unlikeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"remove"}}}
                }}},
                {"payload":{"engagementToolbarStateEntityPayload":{"key":"state","likeState":"TOOLBAR_LIKE_STATE_LIKED"}}},
                {"payload":{"engagementToolbarSurfaceEntityPayload":{"key":"another",
                    "dislikeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"other"}}}
                }}}
            ]}}}
        """).jsonObject
        val root = parseClipComments("abcdefghijk", page).entries.single()
        assertEquals(mapOf(CommentAction.UNLIKE to "remove"), root.tokens)
    }
}
