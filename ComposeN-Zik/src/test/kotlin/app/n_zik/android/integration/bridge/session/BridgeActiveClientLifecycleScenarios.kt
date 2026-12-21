package app.n_zik.android.integration.bridge.session

import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.testing.testApplication
import io.ktor.server.websocket.WebSocketUpgrade
import io.ktor.websocket.close
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.integration.bridge.network.BridgeWebSocketHandshakeFixture.rawUpgrade
import app.n_zik.android.integration.bridge.state.playingSample
import app.n_zik.android.bridge.ActiveDevice
import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.integration.bridge.BridgeServer
import app.n_zik.android.bridge.BridgeStopCode
import app.n_zik.android.integration.bridge.server.BridgeServerController

// The synchronous JUnit scenario waits for both WebSocket upgrades and session cleanup.
internal fun ActiveClientTest.simultaneousUpgrades() = runBlocking {
    val core = newCore()
    val server = BridgeServer(core, portCandidates = listOf(0))
    val port = server.start("127.0.0.1")
    val devices = listOf(deviceA, deviceB) + (1..4).map { store.issue("PC-$it") }
    val sockets = mutableListOf<Socket>()
    try {
        val startBarrier = CompletableDeferred<Unit>()
        val attempts = devices.map { device ->
            async(Dispatchers.IO) {
                startBarrier.await()
                device to rawUpgrade(port, device.deviceToken)
            }
        }
        startBarrier.complete(Unit)
        val outcomes = attempts.awaitAll()
        outcomes.forEach { (_, outcome) -> sockets += outcome.first }

        val winners = outcomes.filter { (_, outcome) -> outcome.second.status == 101 }
        assertEquals(1, winners.size)
        val winner = winners.single().first
        val winnerName = store.devices.value.first { it.deviceId == winner.deviceId }.deviceName
        outcomes.filter { (device, _) -> device !== winner }.forEach { (_, outcome) ->
            assertConflict(outcome.second.status, outcome.second.body, winner, winnerName)
        }
        assertEquals(ActiveDevice(winner.deviceId, winnerName), core.activeDevice.value)
    } finally {
        sockets.forEach { runCatching { it.close() } }
        server.stop(BridgeStopCode.STOP_USER)
    }
}

internal fun ActiveClientTest.abandonedUpgrade() = testApplication {
    val core = newCore()
    val failedUpgrades = AtomicInteger()
    application {
        core.install(this)
        // Ktor answers 101 to any request reaching the WebSocket route: the failure of an
        // upgrade after the claim is simulated by turning the first upgrade into a 500
        install(createApplicationPlugin("FailFirstUpgrade") {
            onCallRespond { _, body ->
                if (body is WebSocketUpgrade && failedUpgrades.getAndIncrement() == 0) {
                    transformBody { TextContent("{}", ContentType.Application.Json, HttpStatusCode.InternalServerError) }
                }
            }
        })
    }
    val ws = wsClient()

    assertNotNull(runCatching { ws.openSession(deviceA.deviceToken) }.exceptionOrNull())
    assertEquals(1, failedUpgrades.get())
    withTimeout(5_000) { while (core.activeDevice.value != null) delay(10) }

    val sessionB = ws.openSession(deviceB.deviceToken)
    assertEquals("snapshot", sessionB.nextJson().type())
    assertEquals(deviceB.deviceId, core.activeDevice.value?.deviceId)
    sessionB.close()
}

internal fun ActiveClientTest.reconnectReplacesSession() = testApplication {
    val core = mount()
    hub.submit(playingSample)
    val ws = wsClient()
    val first = ws.openSession(deviceA.deviceToken)
    assertEquals("snapshot", first.nextJson().type())

    val second = ws.openSession(deviceA.deviceToken)

    val reason = withTimeout(5_000) { first.closeReason.await() }
    assertEquals(BridgeContract.CLOSE_SESSION_REPLACED, reason?.code)
    assertEquals("SESSION_REPLACED", reason?.message)
    val snapshot = second.nextJson()
    assertEquals("snapshot", snapshot.type())
    assertEquals(hub.currentRevision, snapshot["revision"]?.jsonPrimitive?.long)
    assertEquals(ActiveDevice(deviceA.deviceId, "PC-A"), core.activeDevice.value)
    withTimeout(5_000) { while (core.sessionCount != 1) delay(10) }
    // The state goes on, without interruption, on the new session
    hub.submit(playingSample.copy(isPlaying = false))
    val delta = second.nextJson()
    assertEquals("playbackChanged", delta.type())
    assertEquals(hub.currentRevision, delta["revision"]?.jsonPrimitive?.long)
    // The replaced session ended for good: other devices are still refused
    assertConflict(librarySongs(deviceB.deviceToken), deviceA, "PC-A")
    second.close()
}

internal fun ActiveClientTest.closeFreesSession() = testApplication {
    val core = mount()
    val ws = wsClient()
    val sessionA = ws.openSession(deviceA.deviceToken)
    assertEquals("snapshot", sessionA.nextJson().type())

    sessionA.close()
    awaitNoActive(core)

    val sessionB = ws.openSession(deviceB.deviceToken)
    assertEquals("snapshot", sessionB.nextJson().type())
    assertEquals(deviceB.deviceId, core.activeDevice.value?.deviceId)
    sessionB.close()
}

internal fun ActiveClientTest.timeoutFreesSession() = testApplication {
    val core = mount(newCore(pingTimeoutMs = 300))
    val ws = wsClient()
    val sessionA = ws.openSession(deviceA.deviceToken)
    assertEquals("snapshot", sessionA.nextJson().type())

    assertEquals(BridgeContract.CLOSE_PING_TIMEOUT, withTimeout(5_000) { sessionA.closeReason.await() }?.code)
    awaitNoActive(core)

    assertEquals(HttpStatusCode.OK, librarySongs(deviceB.deviceToken).status)
    val sessionB = ws.openSession(deviceB.deviceToken)
    assertEquals("snapshot", sessionB.nextJson().type())
    sessionB.close()
}

internal fun ActiveClientTest.revocationFreesSession() = testApplication {
    val core = mount()
    val ws = wsClient()
    val sessionA = ws.openSession(deviceA.deviceToken)
    assertEquals("snapshot", sessionA.nextJson().type())

    assertTrue(core.revokeDevice(deviceA.deviceId))

    assertEquals(BridgeContract.CLOSE_DEVICE_REVOKED, withTimeout(5_000) { sessionA.closeReason.await() }?.code)
    assertNull(core.activeDevice.value)
    val sessionB = ws.openSession(deviceB.deviceToken)
    assertEquals("snapshot", sessionB.nextJson().type())
    sessionB.close()
}

internal fun ActiveClientTest.kickFreesSession() = testApplication {
    val core = mount()
    val ws = wsClient()
    val sessionA = ws.openSession(deviceA.deviceToken)
    assertEquals("snapshot", sessionA.nextJson().type())

    assertTrue(core.kick(deviceA.deviceId))

    val reason = withTimeout(5_000) { sessionA.closeReason.await() }
    assertEquals(BridgeContract.CLOSE_KICKED, reason?.code)
    assertEquals("KICKED", reason?.message)
    assertNull(core.activeDevice.value)
    assertTrue(store.isPaired(deviceA.deviceId))
    assertNull(core.authorizationFailure("Bearer ${deviceA.deviceToken}"))
    awaitNoActive(core)
    val sessionB = ws.openSession(deviceB.deviceToken)
    assertEquals("snapshot", sessionB.nextJson().type())
    sessionB.close()
}

internal fun ActiveClientTest.kickInvalidatesOldUrls() = testApplication {
    val core = mount()
    val ws = wsClient()
    val sessionA = ws.openSession(deviceA.deviceToken)
    assertEquals("snapshot", sessionA.nextJson().type())
    val before = forgedPath(deviceA.deviceToken)
    assertEquals(HttpStatusCode.OK, client.get(before).status)

    assertTrue(core.kick(deviceA.deviceId))

    val refused = client.get(before)
    assertEquals(HttpStatusCode.Unauthorized, refused.status)
    assertEquals("DEVICE_REVOKED", json(refused.bodyAsText())["code"]?.jsonPrimitive?.content)
    // The kicked device coming back by itself is accepted (contract §6.4)
    awaitNoActive(core)
    val again = ws.openSession(deviceA.deviceToken)
    assertEquals("snapshot", again.nextJson().type())
    val after = forgedPath(deviceA.deviceToken)
    assertEquals(HttpStatusCode.OK, client.get(after).status)
    assertEquals(HttpStatusCode.Unauthorized, client.get(before).status)
    again.close()
}

internal fun ActiveClientTest.kickOfInactiveDevice() = testApplication {
    val core = mount()
    assertFalse(core.kick(deviceA.deviceId))

    val sessionA = wsClient().openSession(deviceA.deviceToken)
    assertEquals("snapshot", sessionA.nextJson().type())

    assertFalse(core.kick(deviceB.deviceId))
    assertEquals(deviceA.deviceId, core.activeDevice.value?.deviceId)
    sessionA.close()
}

internal fun ActiveClientTest.stopFreesSession() = testApplication {
    val core = mount()
    val sessionA = wsClient().openSession(deviceA.deviceToken)
    assertEquals("snapshot", sessionA.nextJson().type())

    core.shutdownSessions(BridgeStopCode.STOP_USER)

    assertNull(core.activeDevice.value)
    assertEquals(BridgeContract.CLOSE_SERVER_STOPPED, withTimeout(5_000) { sessionA.closeReason.await() }?.code)
}

internal fun ActiveClientTest.controllerKick() = testApplication {
    val core = BridgeServerController.createCore("Pixel test", store, hub)
    mount(core)
    try {
        assertFalse(BridgeServerController.kick())
        BridgeServerController.attachCore(core)
        assertNull(BridgeServerController.activeDevice.value)
        val sessionA = wsClient().openSession(deviceA.deviceToken)
        assertEquals("snapshot", sessionA.nextJson().type())

        assertEquals(ActiveDevice(deviceA.deviceId, "PC-A"), BridgeServerController.activeDevice.value)
        assertTrue(BridgeServerController.kick())

        assertEquals(BridgeContract.CLOSE_KICKED, withTimeout(5_000) { sessionA.closeReason.await() }?.code)
        assertNull(BridgeServerController.activeDevice.value)
        assertFalse(BridgeServerController.kick())
        assertTrue(store.isPaired(deviceA.deviceId))
    } finally {
        BridgeServerController.attachCore(null)
    }
    assertNull(BridgeServerController.activeDevice.value)
}
