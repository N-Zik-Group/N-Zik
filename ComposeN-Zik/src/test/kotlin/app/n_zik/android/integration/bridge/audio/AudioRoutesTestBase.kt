package app.n_zik.android.integration.bridge.audio

import java.util.concurrent.atomic.AtomicLong

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals

import app.n_zik.android.bridge.BridgeJson
import app.n_zik.android.bridge.pairing.IssuedDevice
import app.n_zik.android.integration.bridge.audio.AudioRoutesTestFixtures.FakeAudioLibrary
import app.n_zik.android.integration.bridge.audio.AudioRoutesTestFixtures.NOW
import app.n_zik.android.integration.bridge.pairing.InMemoryPairedDeviceStorage
import app.n_zik.android.integration.bridge.pairing.JsonPairedDeviceStore
import app.n_zik.android.integration.bridge.server.BridgeServerCore

internal abstract class AudioRoutesTestBase {
    protected val clock = AtomicLong(NOW)
    private val store = JsonPairedDeviceStore(InMemoryPairedDeviceStorage())
    protected val device: IssuedDevice = store.issue("PC-TEST")
    protected val audio = FakeAudioLibrary()

    protected fun newCore(audioLibrary: AudioLibrary = audio) =
        BridgeServerCore(serverName = "Pixel test", deviceStore = store, clock = clock::get, audioLibrary = audioLibrary)

    protected fun ApplicationTestBuilder.mount(core: BridgeServerCore = newCore()): BridgeServerCore =
        core.also { c -> application { c.install(this) } }

    protected fun errorCode(body: String): String? =
        BridgeJson.parseToJsonElement(body).jsonObject["code"]?.jsonPrimitive?.content

    protected suspend fun ApplicationTestBuilder.forge(trackId: String, body: String = """{"quality":"high"}"""): HttpResponse =
        client.post("/api/v1/audio/${trackId.replace(":", "%3A")}/url") {
            bearerAuth(device.deviceToken)
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    /** Path and query of a forged URL, as the PC plays it. */
    protected suspend fun ApplicationTestBuilder.forgedPath(trackId: String, quality: String = "high"): String {
        val response = forge(trackId, """{"quality":"$quality"}""")
        assertEquals(HttpStatusCode.OK, response.status)
        val url = BridgeJson.parseToJsonElement(response.bodyAsText()).jsonObject["url"]?.jsonPrimitive?.content
        return Url(requireNotNull(url)).encodedPathAndQuery
    }
}
