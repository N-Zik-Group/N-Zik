package app.n_zik.android.integration.bridge.pairing

import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder

import app.n_zik.android.integration.bridge.server.BridgeServerCore
import app.n_zik.android.bridge.pairing.InMemoryPairedDeviceStorage
import app.n_zik.android.bridge.pairing.JsonPairedDeviceStore

internal object BridgePairingTestFixtures {
    class PairingFixture {
        val codes = PairingCodeManager()
        val store = JsonPairedDeviceStore(InMemoryPairedDeviceStorage())
        val core = BridgeServerCore(serverName = "Pixel test", deviceStore = store, pairingCodes = codes)

        fun openCode(): String {
            codes.open()
            return requireNotNull(codes.code.value) { "No active code" }.code
        }
    }

    suspend fun ApplicationTestBuilder.validate(code: String, requestId: String?, deviceName: String = "PC-SALON") =
        client.post("/api/v1/pairing/validate") {
            contentType(ContentType.Application.Json)
            val id = requestId?.let { "\"$it\"" } ?: "null"
            setBody("""{"code":"$code","requestId":$id,"deviceName":"$deviceName"}""")
        }
}
