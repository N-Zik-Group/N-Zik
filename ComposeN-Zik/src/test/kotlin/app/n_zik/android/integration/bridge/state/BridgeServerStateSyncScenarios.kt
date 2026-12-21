package app.n_zik.android.integration.bridge.state

import java.util.concurrent.atomic.AtomicLong

import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.integration.bridge.BridgeServerTest
import app.n_zik.android.integration.bridge.server.BridgeServerCore
import app.n_zik.android.bridge.state.RepeatModeDto

internal fun BridgeServerTest.sendInitialSnapshot() = testApplication {
    val hub = BridgeStateHub()
    hub.submit(playingSample)
    val core = BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll, stateHub = hub)
    mount(core)
    val wsClient = createClient { install(WebSockets) }

    wsClient.webSocket("/api/v1/ws", request = { bearerAuth("valid-token") }) {
        val snapshot = nextJson()
        assertEquals("snapshot", snapshot.type())
        assertEquals(hub.currentRevision, snapshot["revision"]?.jsonPrimitive?.long)
        assertEquals(2, snapshot["queue"]?.jsonArray?.size)
        assertEquals("aaaaaaaaaaa", snapshot["currentTrackId"]?.jsonPrimitive?.content)
    }
}

internal fun BridgeServerTest.sendEmptySnapshot() = testApplication {
    mount(BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll))
    val wsClient = createClient { install(WebSockets) }

    wsClient.webSocket("/api/v1/ws", request = { bearerAuth("valid-token") }) {
        val snapshot = nextJson()
        assertEquals(0L, snapshot["revision"]?.jsonPrimitive?.long)
        assertEquals(0, snapshot["queue"]?.jsonArray?.size)
        assertEquals(-1, snapshot["currentIndex"]?.jsonPrimitive?.int)
        assertEquals(JsonNull, snapshot["currentTrackId"])
        assertEquals("false", snapshot["isPlaying"]?.jsonPrimitive?.content)
    }
}

internal fun BridgeServerTest.echoClientPing() = testApplication {
    // Read by the session coroutines: an atomic counter, not a plain var
    val now = AtomicLong(1_790_000_000_000L)
    val core = BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll, clock = { now.getAndIncrement() })
    mount(core)
    val wsClient = createClient { install(WebSockets) }

    wsClient.webSocket("/api/v1/ws", request = { bearerAuth("valid-token") }) {
        assertEquals("snapshot", nextJson().type())
        send(Frame.Text("""{"type":"ping","clientTimeMs":123456}"""))

        val pong = nextJson()
        assertEquals("pong", pong.type())
        assertEquals(123_456L, pong["clientTimeMs"]?.jsonPrimitive?.long)
        val receivedAt = pong["serverReceiveTimeMs"]?.jsonPrimitive?.long ?: 0L
        val sentAt = pong["serverSendTimeMs"]?.jsonPrimitive?.long ?: 0L
        assertTrue(receivedAt >= 1_790_000_000_000L)
        assertTrue(receivedAt <= sentAt)
    }
}

internal fun BridgeServerTest.answerSnapshotRequest() = testApplication {
    val hub = BridgeStateHub()
    val core = BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll, stateHub = hub)
    mount(core)
    val wsClient = createClient { install(WebSockets) }

    wsClient.webSocket("/api/v1/ws", request = { bearerAuth("valid-token") }) {
        assertEquals(0L, nextJson()["revision"]?.jsonPrimitive?.long)
        hub.submit(playingSample)
        // Skip the deltas: the client acts as if it had lost them
        repeat(2) { nextJson() }

        send(Frame.Text("""{"type":"requestSnapshot"}"""))

        val snapshot = nextJson()
        assertEquals("snapshot", snapshot.type())
        assertEquals(hub.currentRevision, snapshot["revision"]?.jsonPrimitive?.long)
    }
}

internal fun BridgeServerTest.sendConsecutiveDeltas() = testApplication {
    val hub = BridgeStateHub()
    hub.submit(playingSample)
    val core = BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll, stateHub = hub)
    mount(core)
    val wsClient = createClient { install(WebSockets) }

    wsClient.webSocket("/api/v1/ws", request = { bearerAuth("valid-token") }) {
        val base = nextJson()["revision"]?.jsonPrimitive?.long ?: -1L
        hub.submit(playingSample.copy(isPlaying = false))
        hub.submit(playingSample.copy(isPlaying = false, repeatMode = RepeatModeDto.ALL))

        val pause = nextJson()
        assertEquals("playbackChanged", pause.type())
        assertEquals(base + 1, pause["revision"]?.jsonPrimitive?.long)
        val modes = nextJson()
        assertEquals("modesChanged", modes.type())
        assertEquals(base + 2, modes["revision"]?.jsonPrimitive?.long)
        assertEquals("all", modes["repeatMode"]?.jsonPrimitive?.content)
    }
}

internal fun BridgeServerTest.keepRevisionOnHeartbeat() = testApplication {
    val hub = BridgeStateHub()
    hub.submit(playingSample)
    val core = BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll, stateHub = hub, heartbeatIntervalMs = 50)
    mount(core)
    val wsClient = createClient { install(WebSockets) }

    wsClient.webSocket("/api/v1/ws", request = { bearerAuth("valid-token") }) {
        assertEquals("snapshot", nextJson().type())
        val heartbeat = nextJson()
        assertEquals("heartbeat", heartbeat.type())
        assertEquals(hub.currentRevision, heartbeat["revision"]?.jsonPrimitive?.long)
        val next = nextJson()
        assertEquals("heartbeat", next.type())
        assertEquals(hub.currentRevision, next["revision"]?.jsonPrimitive?.long)
    }
}

internal fun BridgeServerTest.closeSilentClient() = testApplication {
    val core = BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll, pingTimeoutMs = 300)
    mount(core)
    val wsClient = createClient { install(WebSockets) }

    wsClient.webSocket("/api/v1/ws", request = { bearerAuth("valid-token") }) {
        assertEquals("snapshot", nextJson().type())

        val reason = withTimeout(5_000) { closeReason.await() }
        assertEquals(BridgeContract.CLOSE_PING_TIMEOUT, reason?.code)
        assertEquals("PING_TIMEOUT", reason?.message)
    }
    withTimeout(5_000) { while (core.sessionCount != 0) delay(10) }
}

internal fun BridgeServerTest.ignoreInvalidClientMessages() = testApplication {
    val core = BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll, pingTimeoutMs = 1_000)
    mount(core)
    val wsClient = createClient { install(WebSockets) }

    wsClient.webSocket("/api/v1/ws", request = { bearerAuth("valid-token") }) {
        assertEquals("snapshot", nextJson().type())
        repeat(10) { i ->
            send(Frame.Text(if (i % 2 == 0) """{"type":"somethingElse"}""" else "{not json"))
            delay(200)
        }

        // Nothing was answered and the session is still open after 2 s (> 1 s timeout, 200 ms gaps)
        assertNull(withTimeoutOrNull(100) { incoming.receive() })
        assertEquals(1, core.sessionCount)
    }
}
