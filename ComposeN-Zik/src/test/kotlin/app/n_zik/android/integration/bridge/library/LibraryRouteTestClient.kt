package app.n_zik.android.integration.bridge.library

import app.n_zik.android.integration.bridge.pairing.AuthResult
import app.n_zik.android.bridge.BridgeJson
import app.n_zik.android.integration.bridge.server.BridgeServerCore
import app.n_zik.android.integration.bridge.pairing.DeviceAuthenticator
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.server.testing.ApplicationTestBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal object LibraryRouteTestClient {
    const val TOKEN = "valid-token"

    val acceptOnly = DeviceAuthenticator { token ->
        if (token == TOKEN) AuthResult.Accepted(deviceId = "test-device") else AuthResult.Revoked
    }

    fun ApplicationTestBuilder.mount(library: LibraryProvider) {
        application { BridgeServerCore(serverName = "Pixel test", authenticator = acceptOnly, libraryProvider = library).install(this) }
    }

    suspend fun ApplicationTestBuilder.getAuthed(path: String): HttpResponse =
        client.get(path) { bearerAuth(TOKEN) }

    suspend fun HttpResponse.json(): JsonObject = BridgeJson.parseToJsonElement(bodyAsText()).jsonObject

    suspend fun HttpResponse.errorCode(): String? = json()["code"]?.jsonPrimitive?.content

    fun JsonObject.itemIds(key: String = "id"): List<String> =
        this.getValue("items").jsonArray.map { it.jsonObject.getValue(key).jsonPrimitive.content }
}
