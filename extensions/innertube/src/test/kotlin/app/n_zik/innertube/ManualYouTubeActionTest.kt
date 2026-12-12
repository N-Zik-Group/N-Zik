package app.n_zik.innertube

import java.io.IOException

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

import app.n_zik.innertube.requests.relatedPage

class ManualYouTubeActionTest {
    private val saved = Innertube.youtubeSessionSnapshot()
    private val browse = Innertube.useLoginForBrowse
    private val search = Innertube.useLoginForSearch
    private val selected = YouTubeSession("SAPISID=mock-cookie", "visitor", "123456789012345678901", "2", true)
    private val requests = mutableListOf<Request>()
    private val account = """{"activeAccountHeaderRenderer":{"accountName":"Channel","channelHandle":"@channel"}}"""
    private var respond: (Request) -> String = { "{}" }

    @BeforeEach
    fun install() {
        Innertube.replaceYouTubeSession(selected)
        mockkObject(Innertube.transport)
        every { Innertube.transport.guardedClient(any(), any(), any()) } answers {
            val allowed = firstArg<() -> Boolean>()
            val route = thirdArg<YouTubeRoute?>()
            HttpClient(OkHttp) {
                install(ContentNegotiation) { json(innertubeResponseJson) }
                engine {
                    config {
                        if (route != null) addInterceptor(route)
                        addInterceptor { chain ->
                            if (!allowed()) throw IOException("Request expired")
                            val request = chain.request()
                            requests += request
                            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                                .apply {
                                    if (request.header("X-Goog-Upload-Command") == "start") {
                                        header("X-Goog-Upload-URL", "https://upload.youtube.com/upload/fixture")
                                    }
                                }
                                .body(respond(request).toResponseBody("application/json".toMediaType())).build()
                        }
                    }
                }
            }
        }
    }

    @AfterEach
    fun restore() {
        unmockkObject(Innertube.transport)
        Innertube.replaceYouTubeSession(saved)
        Innertube.useLoginForBrowse = browse
        Innertube.useLoginForSearch = search
    }

    @Test
    fun `music changes need a positive status even when generic commands are present`() {
        for (status in listOf("null", "\"FAILED\"", "{}", "[]")) {
            val result = Json.parseToJsonElement("""{"status":$status,"commands":[{}]}""").jsonObject
            assertTrue(runCatching { result.requireMusicConfirmation() }.isFailure)
        }
    }

    @Test
    fun `private mutations use the selected page exactly once with browse disabled`() = runTest {
        Innertube.useLoginForBrowse = false
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        respond = { if (requests.size % 2 == 1) account else """{"status":"STATUS_SUCCEEDED"}""" }
        for (rating in YouTubeRating.entries) action.rateVideo("12345678901", rating)
        assertEquals(6, requests.size)
        assertEquals(3, requests.filterIndexed { index, _ -> index % 2 == 1 }.map { it.url.encodedPath }.distinct().size)
        requests.forEach {
            assertEquals("2", it.header("X-Goog-AuthUser"))
            assertEquals(selected.dataSyncId, it.header("X-Goog-PageId"))
        }
        assertFalse(Innertube.useLoginForBrowse)
    }

    @Test
    fun `missing or mismatched private entity is never replaced with a video id`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        for (entity in listOf("", "video", "real")) {
            val row = Json.parseToJsonElement("""
                {"flexColumns":[{"text":{"runs":[{"text":"Track"}]}}],"playlistItemData":{"videoId":"video"},
                "menu":{"deletePrivatelyOwnedEntityEndpoint":{"entityId":"$entity"}}}
            """).jsonObject
            val track = requireNotNull(privateTrack(action, row))
            assertEquals(entity == "real", track.canDelete)
            if (!track.canDelete) assertTrue(runCatching { action.deletePrivateTrack(track) }.isFailure)
        }
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `a switch during verification stops the mutation and an offline action cannot start`() = runTest {
        assertNull(Innertube.manualYouTubeAction("@channel") { false })
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        respond = {
            Innertube.replaceYouTubeSession(selected.copy(dataSyncId = "other", delegated = false))
            account
        }
        assertTrue(runCatching { action.rateVideo("12345678901", YouTubeRating.Like) }.isFailure)
        assertEquals(1, requests.size)
        Innertube.replaceYouTubeSession(selected)
        assertFalse(action.isCurrent())
        Innertube.replaceYouTubeSession(YouTubeSession(null, null, null, null))
        assertNull(Innertube.manualYouTubeAction("@channel") { true })
    }

    @Test
    fun `delegated search suggestions and direct Next route only when their own login is enabled`() = runTest {
        for (browseLogin in listOf(false, true)) for (searchLogin in listOf(false, true)) {
            Innertube.useLoginForBrowse = browseLogin
            Innertube.useLoginForSearch = searchLogin
            requests.clear()
            Innertube.search(query = "query")
            Innertube.search(continuation = "cursor")
            Innertube.getSearchSuggestions("query")
            Innertube.next("12345678901")
            Innertube.next(null, continuation = "next-page")
            Innertube.next("12345678901", hl = "fr", setLogin = true)
            Innertube.next("12345678901", setLogin = false)
            Innertube.next("12345678901", hl = "fr", setLogin = false)
            val expected = listOf(searchLogin, searchLogin, searchLogin, browseLogin, browseLogin, browseLogin, false, false)
            assertEquals(expected.size, requests.size)
            requests.zip(expected).forEach { (request, loggedIn) ->
                assertEquals(loggedIn, request.header("Authorization") != null)
                assertEquals(loggedIn, request.header("Cookie")?.contains("SAPISID=mock-cookie") == true)
                assertEquals(selected.dataSyncId.takeIf { loggedIn }, request.header("X-Goog-PageId"))
                if (loggedIn) assertEquals(selected.authUser, request.header("X-Goog-AuthUser"))
            }
        }
    }

    @Test
    fun `Home and Next obey browse independently of search and explicit guest requests`() = runTest {
        for (browseLogin in listOf(false, true)) for (searchLogin in listOf(false, true)) {
            Innertube.useLoginForBrowse = browseLogin
            Innertube.useLoginForSearch = searchLogin
            for (requested in listOf(false, true)) {
                requests.clear()
                val scope = captureYouTubeHomeBrowseScope(Innertube, requested)
                browseYouTubeHomePage(scope, null)
                Innertube.relatedPage("12345678901", requested)?.getOrThrow()
                assertEquals(2, requests.size)
                requests.forEach {
                    assertEquals(requested && browseLogin, it.header("Authorization") != null)
                    assertEquals(selected.dataSyncId.takeIf { requested && browseLogin }, it.header("X-Goog-PageId"))
                }
            }
        }
    }

    @Test
    fun `switch during Next rejects the related request and retry of a prior Home cursor`() = runTest {
        Innertube.useLoginForBrowse = true
        val scope = captureYouTubeHomeBrowseScope(Innertube, true)
        respond = {
            Innertube.useLoginForBrowse = false
            """{"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{
                "watchNextTabbedResultsRenderer":{"tabs":[{"tabRenderer":{"title":"Related",
                "endpoint":{"browseEndpoint":{"browseId":"related"}}}}]}}}}}"""
        }
        assertTrue(runCatching { Innertube.relatedPage("12345678901", true)?.getOrThrow() }.isFailure)
        assertTrue(runCatching { browseYouTubeHomePage(scope, "stale") }.isFailure)
        assertEquals(1, requests.size)
    }

    @Test
    fun `wrong channel returned by the provider never authorizes a write`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        respond = { account.replace("@channel", "@other") }
        assertTrue(runCatching { action.rateVideo("12345678901", YouTubeRating.Dislike) }.isFailure)
        assertEquals(1, requests.size)
    }

    @Test
    fun `streaming upload reads the chosen file once and reports bounded progress`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        val bytes = ByteArray(150_000) { it.toByte() }
        var opens = 0
        val progress = mutableListOf<Long>()
        val sent = Buffer()
        respond = { request ->
            when (requests.size) {
                1 -> account
                2 -> "{}"
                else -> {
                    requireNotNull(request.body).writeTo(sent)
                    """{"sessionStatus":{"state":"FINALIZED"}}"""
                }
            }
        }
        action.uploadPrivateTrack("music.mp3", bytes.size.toLong(), { opens++; bytes.inputStream() }) { progress += it }
        assertEquals(1, opens)
        assertEquals(3, requests.size)
        assertTrue(bytes.contentEquals(sent.readByteArray()))
        assertEquals(listOf(65536L, 131072L, 150000L), progress)
    }

    @Test
    fun `a switched upload cannot open the selected audio source`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        var opened = false
        respond = {
            if (requests.size == 2) Innertube.replaceYouTubeSession(selected.copy(authUser = "1"))
            account
        }
        val result = runCatching {
            action.uploadPrivateTrack("music.mp3", 1, { opened = true; byteArrayOf(1).inputStream() }) {}
        }
        assertTrue(result.isFailure)
        assertFalse(opened)
        assertEquals(2, requests.size)
    }

    @Test
    fun `feedback checks consent before transmission and accepts only one processed event`() = runTest {
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        var allowed = true
        respond = {
            allowed = false
            account
        }
        assertTrue(runCatching { action.submitHistoryFeedback("event") { allowed } }.isFailure)
        assertEquals(1, requests.size)

        for (processed in listOf(true, false)) {
            requests.clear()
            respond = {
                if (requests.size == 1) account else """{"feedbackResponses":[{"isProcessed":$processed}]}"""
            }
            assertEquals(processed, runCatching { action.submitHistoryFeedback("event") { true } }.isSuccess)
            assertEquals(2, requests.size)
            val payload = Buffer().also { requireNotNull(requests.last().body).writeTo(it) }.readUtf8()
            assertEquals("""["event"]""", Json.parseToJsonElement(payload).jsonObject["feedbackTokens"].toString())
        }
        requests.clear()
        respond = { if (requests.size == 1) account else throw IOException("Interrupted") }
        assertTrue(runCatching { action.submitHistoryFeedback("event") { true } }.isFailure)
        assertEquals(2, requests.size)
    }

    @Test
    fun `playlist suggestions use only the suggestion reload cursor and cannot cross accounts`() = runTest {
        Innertube.useLoginForBrowse = true
        val action = requireNotNull(Innertube.manualYouTubeAction("@channel") { true })
        val suggestions = YouTubePlaylistSuggestions(action, "VLPLtest")
        val item = """{"musicResponsiveListItemRenderer":{"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{
            "text":{"runs":[{"text":"Track","navigationEndpoint":{"watchEndpoint":{"videoId":"12345678901"}}}]}}}]}}"""
        val shelf = """{"contents":[$item],"continuations":[{"reloadContinuationData":{"continuation":"refresh"}}]}"""
        respond = {
            when (requests.size) {
                1, 4 -> account
                2 -> """{"contents":{"twoColumnBrowseResultsRenderer":{"secondaryContents":{"sectionListRenderer":{
                    "contents":[{"musicPlaylistShelfRenderer":{"contents":[$item]}}],
                    "continuations":[{"nextContinuationData":{"continuation":"suggestions"}}]}}}}}"""
                3, 5 -> """{"continuationContents":{"musicShelfContinuation":$shelf}}"""
                else -> error("Unexpected request")
            }
        }
        repeat(2) { assertEquals("12345678901", suggestions.load().single().key) }
        assertEquals(5, requests.size)
        fun cursor(request: Request): String {
            val payload = Buffer().also { requireNotNull(request.body).writeTo(it) }.readUtf8()
            val body = Json.parseToJsonElement(payload).jsonObject
            assertEquals("VLPLtest", body.getValue("browseId").jsonPrimitive.content)
            return body.getValue("continuation").jsonPrimitive.content
        }
        assertEquals("suggestions", cursor(requests[2]))
        assertEquals("refresh", cursor(requests[4]))
        requests.clear()
        val direct = YouTubePlaylistSuggestions(action, "VLPLtest")
        respond = {
            when (requests.size) {
                1, 3, 5 -> account
                2 -> """{"contents":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":$shelf}]}}}"""
                4, 6 -> """{"continuationContents":{"musicShelfContinuation":$shelf}}"""
                else -> error("Unexpected request")
            }
        }
        repeat(3) { assertEquals("12345678901", direct.load().single().key) }
        assertEquals("refresh", cursor(requests[3]))
        assertEquals("refresh", cursor(requests[5]))
        Innertube.replaceYouTubeSession(selected.copy(dataSyncId = "other", delegated = false))
        assertTrue(runCatching { suggestions.load() }.isFailure)
        assertTrue(runCatching { direct.load() }.isFailure)
        assertEquals(6, requests.size)
    }

    @Test
    fun `explicit session state takes precedence over logged out feedback`() {
        val feedback = """"serviceTrackingParams":[{"service":"GFEEDBACK","params":[{"key":"logged_in","value":"0"}]}]"""
        fun page(extra: String) = Json.parseToJsonElement("""{"responseContext":{$feedback$extra}}""").jsonObject
        assertTrue(page("").isSignedOutResponse())
        assertFalse(page(""","mainAppWebResponseContext":{"loggedOut":false}""").isSignedOutResponse())
        assertFalse(Json.parseToJsonElement("{}").jsonObject.isSignedOutResponse())
    }

    @Test
    fun `disabled history makes no player playback or watchtime request`() = runTest {
        Innertube.publishPlayback("12345678901", "unused", false, Innertube.browseSessionGeneration.value) { false }
        assertTrue(requests.isEmpty())
    }
}
