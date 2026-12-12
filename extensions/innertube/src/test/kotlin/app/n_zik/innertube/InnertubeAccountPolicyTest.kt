package app.n_zik.innertube

import com.metrolist.innertubex.InnerTube
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class InnertubeAccountPolicyTest {
    @Test
    fun `browse and search authenticate independently on first page continuation and suggestions`() = runTest {
        val authenticated = mutableListOf<Boolean>()
        val hasCookie = mutableListOf<Boolean>()
        val mediaType = "application/json".toMediaType()
        HttpClient(OkHttp) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            engine {
                config {
                    addInterceptor(WebRemixBrowseContinuation)
                    addInterceptor { chain ->
                        val request = chain.request()
                        authenticated += request.header("Authorization") != null
                        hasCookie += request.header("Cookie")?.contains("SAPISID=mock-cookie") == true
                        Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("{}".toResponseBody(mediaType))
                            .build()
                    }
                }
            }
        }.use { client ->
            val original = Innertube.innerTubeX
            val originalSearchMode = Innertube.useLoginForSearch
            val transport = InnerTube(client).apply {
                cookie = "SAPISID=mock-cookie"
                visitorData = "mock-visitor"
            }
            Innertube.innerTubeX = transport
            try {
                for (browseLogin in listOf(false, true)) {
                    for (searchLogin in listOf(false, true)) {
                        transport.useLoginForBrowse = browseLogin
                        Innertube.useLoginForSearch = searchLogin
                        authenticated.clear()
                        hasCookie.clear()
                        Innertube.browse(browseId = "browse-id")
                        Innertube.browse(continuation = "browse-cursor")
                        Innertube.search(query = "query")
                        Innertube.search(continuation = "search-cursor")
                        Innertube.getSearchSuggestions("query")
                        val expected = listOf(browseLogin, browseLogin, searchLogin, searchLogin, searchLogin)
                        assertEquals(expected, authenticated, "Authentication: Browse=$browseLogin Search=$searchLogin")
                        assertEquals(expected, hasCookie, "Cookie: Browse=$browseLogin Search=$searchLogin")
                    }
                }
            } finally {
                Innertube.innerTubeX = original
                Innertube.useLoginForSearch = originalSearchMode
                transport.close()
            }
        }
    }
}
