package app.n_zik.innertube

import com.metrolist.innertubex.InnerTube
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

import app.n_zik.innertube.models.BrowseEndpoint

class ArtistBrowseTabTest {
    @Test
    fun `catalogue reads rows from a later tab instead of the earlier header`() = runTest {
        withArtistCatalogue(
            login = false,
            responses = listOf(
                tabs("""{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                    {"musicDescriptionShelfRenderer":{}}
                ]}}}},$catalogueTab"""),
            ),
        ) { requests ->
            val page = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()

            assertEquals(listOf("MPREfirst"), page.items.map { it.key })
            assertNotNull(page.continuation)
            assertEquals(listOf(ObservedRequest("UCartist", null, false)), requests)
        }
    }

    @Test
    fun `a cursor cannot send a request after the browse login generation changes`() = runTest {
        withArtistCatalogue(login = false, responses = listOf(tabs(catalogueTab))) { requests ->
            val page = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()
            Innertube.useLoginForBrowse = true

            val next = YtMusic.getArtistItemsContinuation(requireNotNull(page.continuation))

            assertInstanceOf(CancellationException::class.java, next.exceptionOrNull())
            assertEquals(listOf(ObservedRequest("UCartist", null, false)), requests)
        }
    }

    @Test
    fun `tab follow-up and continuation use the same browse login preference as the first request`() = runTest {
        val lazyTab = """{"tabRenderer":{"endpoint":{"browseEndpoint":{"browseId":"UCartist-list"}}}}"""
        val continuation = """{"continuationContents":{"gridContinuation":{"items":[]}}}"""
        for (login in listOf(false, true)) {
            withArtistCatalogue(
                login,
                listOf(tabs("""{"tabRenderer":{}},$lazyTab"""), tabs(catalogueTab), continuation),
            ) { requests ->
                val page = YtMusic.getArtistItemsPage(BrowseEndpoint("UCartist", null)).getOrThrow()
                val last = requireNotNull(YtMusic.getArtistItemsContinuation(requireNotNull(page.continuation)).getOrThrow())

                assertEquals(listOf("MPREfirst"), page.items.map { it.key })
                assertNull(last.continuation)
                assertEquals(
                    listOf(
                        ObservedRequest("UCartist", null, login),
                        ObservedRequest("UCartist-list", null, login),
                        ObservedRequest(null, "next-artists", login),
                    ),
                    requests,
                )
            }
        }
    }

    private suspend fun withArtistCatalogue(
        login: Boolean,
        responses: List<String>,
        verify: suspend (List<ObservedRequest>) -> Unit,
    ) {
        val requests = mutableListOf<ObservedRequest>()
        val mediaType = "application/json".toMediaType()
        HttpClient(OkHttp) {
            install(ContentNegotiation) { json(innertubeResponseJson) }
            engine {
                config {
                    addInterceptor(WebRemixBrowseContinuation)
                    addInterceptor { chain ->
                        val request = chain.request()
                        val body = Buffer().also { requireNotNull(request.body).writeTo(it) }.readUtf8()
                        val browseId = Json.parseToJsonElement(body).jsonObject["browseId"]?.jsonPrimitive?.contentOrNull
                        val payload = responses[requests.size]
                        requests += ObservedRequest(
                            browseId,
                            request.url.queryParameter("continuation"),
                            request.header("Authorization") != null,
                        )
                        Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "application/json")
                            .body(payload.toResponseBody(mediaType))
                            .build()
                    }
                }
            }
        }.use { client ->
            val original = Innertube.innerTubeX
            val transport = InnerTube(client).apply {
                cookie = "SAPISID=mock-cookie"
                visitorData = "mock-visitor"
                useLoginForBrowse = login
            }
            Innertube.innerTubeX = transport
            try {
                verify(requests)
            } finally {
                Innertube.innerTubeX = original
                transport.close()
            }
        }
    }

    private fun tabs(entries: String) = """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[$entries]}}}"""

    private val catalogueTab = """{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
        {"gridRenderer":{"items":[{"musicTwoRowItemRenderer":{
            "navigationEndpoint":{"browseEndpoint":{"browseId":"MPREfirst"}}, "title":{"runs":[{"text":"Album"}]}
        }}],"continuations":[{"nextContinuationData":{"continuation":"next-artists"}}]}}
    ]}}}}"""

    private data class ObservedRequest(val browseId: String?, val cursor: String?, val authenticated: Boolean)
}
