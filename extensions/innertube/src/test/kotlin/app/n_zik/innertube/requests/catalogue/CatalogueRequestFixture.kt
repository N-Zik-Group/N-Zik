package app.n_zik.innertube.requests.catalogue

import app.n_zik.innertube.clients.YouTubeRoute
import app.n_zik.innertube.clients.route

import java.io.IOException

import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.transport.WebRemixBrowseContinuation
import app.n_zik.innertube.transport.innertubeResponseJson

internal abstract class CatalogueRequestFixture {
    private val saved = Innertube.youtubeSessionSnapshot()
    private val browse = Innertube.useLoginForBrowse
    private val search = Innertube.useLoginForSearch
    protected val selected = YouTubeSession("SAPISID=mock-cookie", "visitor", "123456789012345678901", "2", true)
    protected val requests = mutableListOf<Request>()
    protected var responseCode = 200
    protected var respond: (Request) -> String = { "{}" }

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
                        addInterceptor(WebRemixBrowseContinuation)
                        if (route != null) addInterceptor(route)
                        addInterceptor { chain ->
                            if (!allowed()) throw IOException("Request expired")
                            val request = chain.request()
                            requests += request
                            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(responseCode).message("Fixture")
                                .header("Content-Type", "application/json")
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

    protected fun Request.payload() = Json.parseToJsonElement(
        Buffer().also { requireNotNull(body).writeTo(it) }.readUtf8(),
    ).jsonObject
}
