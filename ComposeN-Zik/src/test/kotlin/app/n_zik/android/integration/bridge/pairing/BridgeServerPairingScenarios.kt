package app.n_zik.android.integration.bridge.pairing

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.integration.bridge.pairing.BridgePairingTestFixtures.PairingFixture
import app.n_zik.android.integration.bridge.pairing.BridgePairingTestFixtures.validate
import app.n_zik.android.integration.bridge.state.BridgeStateHub
import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeJson
import app.n_zik.android.integration.bridge.BridgeServerTest
import app.n_zik.android.integration.bridge.server.BridgeServerController
import app.n_zik.android.integration.bridge.server.BridgeServerCore
import app.n_zik.android.integration.bridge.state.BridgeState
import app.n_zik.android.bridge.pairing.InMemoryPairedDeviceStorage
import app.n_zik.android.bridge.pairing.JsonPairedDeviceStore
import app.n_zik.android.bridge.pairing.OfferResult

private const val REQUEST_ID = "q1w2e3r4t5y6u7i8o9p0aa"

internal fun BridgeServerTest.validatesBoundQr() = testApplication {
    val fixture = PairingFixture()
    mount(fixture.core)
    val code = fixture.openCode()
    fixture.codes.bindRequestId(REQUEST_ID)

    val response = validate(code, REQUEST_ID)

    assertEquals(HttpStatusCode.OK, response.status)
    val json = BridgeJson.parseToJsonElement(response.bodyAsText()).jsonObject
    val token = json["deviceToken"]?.jsonPrimitive?.content.orEmpty()
    assertEquals(43, token.length)
    assertEquals(11, json["deviceId"]?.jsonPrimitive?.content?.length)
    assertEquals("Pixel test", json["serverName"]?.jsonPrimitive?.content)
    // Port the request reached: 80 on Ktor's test host
    assertEquals(80, json["serverPort"]?.jsonPrimitive?.int)
    assertEquals(listOf("PC-SALON"), fixture.store.devices.value.map { it.deviceName })
    assertNull(fixture.core.authorizationFailure("Bearer $token"))
}

internal fun BridgeServerTest.validatesManualCode() = testApplication {
    val fixture = PairingFixture()
    mount(fixture.core)
    val code = fixture.openCode()

    val response = validate("${code.take(3)}-${code.drop(3)}".lowercase(), null)

    assertEquals(HttpStatusCode.OK, response.status)
    assertEquals(1, fixture.store.devices.value.size)
}

internal fun BridgeServerTest.rejectsWrongUnboundOrReplayedRequest() = testApplication {
    val fixture = PairingFixture()
    mount(fixture.core)
    val code = fixture.openCode()
    fixture.codes.bindRequestId(REQUEST_ID)
    val wrong = if (code == "222222") "333333" else "222222"

    assertEquals("PAIRING_REJECTED", errorCode(validate(wrong, null).bodyAsText()))
    assertEquals("PAIRING_REJECTED", errorCode(validate(code, "zzzzzzzzzzzzzzzzzzzzzz").bodyAsText()))
    assertEquals(HttpStatusCode.OK, validate(code, REQUEST_ID).status)
    val replay = validate(code, REQUEST_ID)
    assertEquals(HttpStatusCode.Forbidden, replay.status)
    assertEquals("PAIRING_REJECTED", errorCode(replay.bodyAsText()))
}

internal fun BridgeServerTest.rejectsClosedPairing() = testApplication {
    mount(BridgeServerCore(serverName = "Pixel test"))

    val response = validate("ABCDEF", null)

    assertEquals(HttpStatusCode.Forbidden, response.status)
    assertEquals("PAIRING_REJECTED", errorCode(response.bodyAsText()))
}

internal fun BridgeServerTest.rateLimitsSixthAttempt() = testApplication {
    val fixture = PairingFixture()
    mount(fixture.core)
    val code = fixture.openCode()

    repeat(5) { assertEquals(HttpStatusCode.Forbidden, validate("222222", null).status) }
    val limited = validate(code, null)

    assertEquals(HttpStatusCode.TooManyRequests, limited.status)
    val json = BridgeJson.parseToJsonElement(limited.bodyAsText()).jsonObject
    assertEquals("RATE_LIMITED", json["code"]?.jsonPrimitive?.content)
    assertTrue((json["retryAfterMs"]?.jsonPrimitive?.long ?: 0L) > 0L)
    assertTrue(fixture.store.devices.value.isEmpty())
}

internal fun BridgeServerTest.rejectsInvalidBody() = testApplication {
    val fixture = PairingFixture()
    mount(fixture.core)
    val code = fixture.openCode()

    assertEquals("BAD_REQUEST", errorCode(validate(code, null, deviceName = "  ").bodyAsText()))
    val malformed = client.post("/api/v1/pairing/validate") { setBody("{not json") }
    assertEquals(HttpStatusCode.BadRequest, malformed.status)
    val oversized = validate(code, null, deviceName = "x".repeat(5_000))
    assertEquals(HttpStatusCode.BadRequest, oversized.status)
}

internal fun BridgeServerTest.validatesControllerOffer() = testApplication {
    val store = JsonPairedDeviceStore(InMemoryPairedDeviceStorage())
    val core = BridgeServerController.createCore("Pixel test", store, BridgeStateHub())
    mount(core)
    ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { listener ->
        val offerBody = CompletableFuture<String>()
        thread(isDaemon = true) {
            runCatching {
                listener.accept().use { socket ->
                    val input = socket.getInputStream().bufferedReader()
                    val head = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val length = head.first { it.startsWith("Content-Length:") }.substringAfter(':').trim().toInt()
                    val body = CharArray(length)
                    var read = 0
                    while (read < length) {
                        val count = input.read(body, read, length - read)
                        if (count < 0) break
                        read += count
                    }
                    offerBody.complete(String(body, 0, read))
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".toByteArray())
                }
            }.onFailure { offerBody.completeExceptionally(it) }
        }
        try {
            BridgeServerController.attachCore(core)
            BridgeServerController.publish(BridgeState.Running("127.0.0.1", 42420, viaHotspot = false))
            BridgeServerController.openPairing()
            val payload = PairingQrPayload(REQUEST_ID, "PC-SALON", listener.localPort, listOf("127.0.0.1"))

            assertTrue(BridgeServerController.sendOffer(payload) is OfferResult.Accepted)

            val offer = BridgeJson.parseToJsonElement(offerBody.get(5, TimeUnit.SECONDS)).jsonObject
            assertEquals(42420, offer["serverPort"]?.jsonPrimitive?.int)
            assertEquals("Pixel test", offer["serverName"]?.jsonPrimitive?.content)
            val code = offer["code"]?.jsonPrimitive?.content.orEmpty()
            assertEquals(BridgeServerController.pairingCode.value?.code, code)
            coroutineScope {
                val pairedEvent = async(start = CoroutineStart.UNDISPATCHED) { BridgeServerController.pairedEvents.first() }
                assertEquals(HttpStatusCode.OK, validate(code, REQUEST_ID).status)
                assertEquals(listOf("PC-SALON"), store.devices.value.map { it.deviceName })
                // A successful pairing closes pairing mode and announces the device (success toast)
                assertNull(BridgeServerController.pairingCode.value)
                assertEquals("PC-SALON", withTimeout(5_000) { pairedEvent.await() })
            }
        } finally {
            BridgeServerController.closePairing()
            BridgeServerController.attachCore(null)
            BridgeServerController.publish(BridgeState.Stopped)
        }
        assertNull(BridgeServerController.pairingCode.value)
    }
}

internal fun BridgeServerTest.closesRevokedSocket() = testApplication {
    val fixture = PairingFixture()
    mount(fixture.core)
    val other = fixture.store.issue("PC-2")
    val code = fixture.openCode()
    val json = BridgeJson.parseToJsonElement(validate(code, null).bodyAsText()).jsonObject
    val token = json["deviceToken"]?.jsonPrimitive?.content.orEmpty()
    val deviceId = json["deviceId"]?.jsonPrimitive?.content.orEmpty()
    val wsClient = createClient { install(WebSockets) }

    wsClient.webSocket("/api/v1/ws", request = { bearerAuth(token) }) {
        withTimeout(5_000) { while (fixture.core.sessionCount == 0) delay(10) }

        assertTrue(fixture.core.revokeDevice(deviceId))

        val reason = withTimeout(5_000) { closeReason.await() }
        assertEquals(BridgeContract.CLOSE_DEVICE_REVOKED, reason?.code)
    }
    assertEquals("DEVICE_REVOKED", fixture.core.authorizationFailure("Bearer $token")?.code)
    assertNull(fixture.core.authorizationFailure("Bearer ${other.deviceToken}"))
}
