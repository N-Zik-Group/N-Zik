package app.n_zik.android.bridge

import app.n_zik.android.bridge.audio.AudioLibrary
import app.n_zik.android.bridge.audio.AudioOpenResult
import app.n_zik.android.bridge.audio.AudioTrackInfo
import app.n_zik.android.bridge.library.LibraryProvider
import app.n_zik.android.bridge.library.SongFilter
import app.n_zik.android.bridge.library.SongSort
import app.n_zik.android.bridge.library.TopPeriod
import app.n_zik.android.bridge.library.libSong
import app.n_zik.android.bridge.pairing.InMemoryPairedDeviceStorage
import app.n_zik.android.bridge.pairing.JsonPairedDeviceStore
import app.n_zik.android.bridge.state.BridgeStateHub
import app.n_zik.android.bridge.state.RepeatModeDto
import app.n_zik.android.bridge.state.TrackDto
import app.n_zik.android.bridge.state.playingSample
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicLong
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BridgeServerTest {

    internal val acceptAll = DeviceAuthenticator { AuthResult.Accepted(deviceId = "test-device") }

    internal fun ApplicationTestBuilder.mount(core: BridgeServerCore) {
        application { core.install(this) }
    }

    internal fun errorCode(body: String): String? =
        BridgeJson.parseToJsonElement(body).jsonObject["code"]?.jsonPrimitive?.content

    @Test
    fun `meta returns the contract version, server name and server time`() = testApplication {
        mount(
            BridgeServerCore(
                serverName = "Pixel test",
                clock = { 1_790_000_000_000L },
                // The ABI probe is unusable in JVM unit tests: inject a device
                // that can run the FFmpeg module
                featuresProvider = { BridgeContract.features(ffmpegAvailable = true) },
            )
        )

        val response = client.get("/api/v1/meta")

        assertEquals(HttpStatusCode.OK, response.status)
        val json = BridgeJson.parseToJsonElement(response.bodyAsText()).jsonObject
        assertEquals("1.12.0", json["contractVersion"]?.jsonPrimitive?.content)
        assertEquals("Pixel test", json["serverName"]?.jsonPrimitive?.content)
        assertEquals(1_790_000_000_000L, json["serverTimeMs"]?.jsonPrimitive?.long)
        // Since 1.11.0 the phone's UI language is no longer served
        assertNull(json["language"])
        assertEquals(
            listOf(
                "pairing.qr",
                "pairing.manual",
                "playback",
                "queue",
                "library.songs",
                "library.playlists",
                "library.albums",
                "library.artists",
                "library.sort",
                "library.write",
                "library.cache",
                "library.rewind",
                "library.dislikeMode",
                // Runtime ABI gate (injected in the mount above): the device can run the module
                "library.ffmpeg",
                "library.live",
                "artwork",
                "audio",
                "audio.output",
                "ws.state",
                // Since 1.10.0: whole-list queue commands, list locator, UI settings, toast relay
                "queue.fullList",
                "library.locate",
                "ui.settings",
                "ui.toasts",
                // Since 1.12.0: the smart-shuffle recommendations of the Songs tab
                "library.recommendations",
            ),
            json["features"]?.jsonArray?.map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun `meta omits the ffmpeg library feature when the device cannot run the module`() = testApplication {
        mount(
            BridgeServerCore(
                serverName = "Pixel test",
                featuresProvider = { BridgeContract.features(ffmpegAvailable = false) },
            )
        )

        val response = client.get("/api/v1/meta")

        assertEquals(HttpStatusCode.OK, response.status)
        val json = BridgeJson.parseToJsonElement(response.bodyAsText()).jsonObject
        assertNotNull(json["features"]?.jsonArray)
        val features = (json["features"]?.jsonArray ?: emptyList()).map { it.jsonPrimitive.content }
        assertFalse("library.ffmpeg" in features)
        assertTrue("playback" in features)
    }

    @Test
    fun `unknown route returns a JSON NOT_FOUND error`() = testApplication {
        mount(BridgeServerCore(serverName = "Pixel test"))

        val response = client.get("/api/v1/does-not-exist")

        assertEquals(HttpStatusCode.NotFound, response.status)
        assertEquals("NOT_FOUND", errorCode(response.bodyAsText()))
    }

    @Test
    fun `missing or non-Bearer authorization is UNAUTHORIZED`() {
        val core = BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll)

        assertEquals("UNAUTHORIZED", core.authorizationFailure(null)?.code)
        assertEquals("UNAUTHORIZED", core.authorizationFailure("Basic dXNlcjpwYXNz")?.code)
        assertEquals("UNAUTHORIZED", core.authorizationFailure("Bearer ")?.code)
    }

    @Test
    fun `unknown token is DEVICE_REVOKED and a known token is accepted`() {
        val rejecting = BridgeServerCore(serverName = "Pixel test")
        val accepting = BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll)

        assertEquals("DEVICE_REVOKED", rejecting.authorizationFailure("Bearer unknown-token")?.code)
        assertNull(accepting.authorizationFailure("Bearer valid-token"))
    }

    @Test
    fun `websocket handshake with a rejected token opens no session`() = testApplication {
        val core = BridgeServerCore(serverName = "Pixel test")
        mount(core)
        val wsClient = createClient { install(WebSockets) }

        val failure = runCatching {
            wsClient.webSocket("/api/v1/ws", request = { bearerAuth("unknown-token") }) { }
        }.exceptionOrNull()

        assertNotNull(failure)
        assertEquals(0, core.sessionCount)
    }

    internal suspend fun DefaultClientWebSocketSession.nextJson(): JsonObject =
        withTimeout(5_000) { BridgeJson.parseToJsonElement((incoming.receive() as Frame.Text).readText()).jsonObject }

    internal fun JsonObject.type(): String? = this["type"]?.jsonPrimitive?.content

    @Test
    fun `stopping sends the serverStopped frame last then closes with 1001`() = testApplication {
        val hub = BridgeStateHub()
        val core = BridgeServerCore(serverName = "Pixel test", authenticator = acceptAll, stateHub = hub, heartbeatIntervalMs = 20)
        mount(core)
        val wsClient = createClient { install(WebSockets) }

        wsClient.webSocket("/api/v1/ws", request = { bearerAuth("valid-token") }) {
            assertEquals("snapshot", nextJson().type())
            // State traffic right before the stop must never follow serverStopped
            hub.submit(playingSample)
            core.shutdownSessions(BridgeStopCode.TIMEOUT)
            hub.submit(playingSample.copy(isPlaying = false))

            val frames = mutableListOf<JsonObject>()
            while (true) {
                val frame = withTimeout(5_000) { incoming.receiveCatching() }.getOrNull() ?: break
                frames += BridgeJson.parseToJsonElement((frame as Frame.Text).readText()).jsonObject
            }
            val last = frames.last()
            assertEquals("serverStopped", last.type())
            assertEquals("TIMEOUT", last["code"]?.jsonPrimitive?.content)
            assertEquals(1, frames.count { it.type() == "serverStopped" })

            val reason = withTimeout(5_000) { closeReason.await() }
            assertEquals(BridgeContract.CLOSE_SERVER_STOPPED, reason?.code)
        }
    }

    // --- State synchronisation (contract §6.3, §7) ---

    @Test
    fun `first message is the snapshot at the current revision`() = testApplication {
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

    @Test
    fun `empty player gives an empty snapshot`() = testApplication {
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

    @Test
    fun `ping gets an immediate pong with the client time copied`() = testApplication {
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

    @Test
    fun `requestSnapshot is answered with a snapshot at the current revision`() = testApplication {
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

    @Test
    fun `player changes are pushed as consecutive deltas`() = testApplication {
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

    @Test
    fun `heartbeat carries the current revision without incrementing it`() = testApplication {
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

    @Test
    fun `silent client is closed with 4008 PING_TIMEOUT`() = testApplication {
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

    @Test
    fun `unknown or invalid client messages are ignored but keep the session alive`() = testApplication {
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

    @Test
    fun `requests received while stopping get SERVER_STOPPING`() = testApplication {
        val core = BridgeServerCore(serverName = "Pixel test")
        mount(core)
        core.shutdownSessions(BridgeStopCode.STOP_USER)

        val response = client.get("/api/v1/meta")

        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertEquals("SERVER_STOPPING", errorCode(response.bodyAsText()))
    }

    // --- Pairing (contract §4.5) and device authentication (contract §2, §4.7) ---

    @Test
    fun `QR validation with the bound requestId issues a token`() =
        validatesBoundQr()

    @Test
    fun `manual validation with a null requestId is accepted`() =
        validatesManualCode()

    @Test
    fun `wrong code, unbound requestId and replay are PAIRING_REJECTED`() =
        rejectsWrongUnboundOrReplayedRequest()

    @Test
    fun `validation without an open pairing mode is rejected`() =
        rejectsClosedPairing()

    @Test
    fun `sixth attempt in a minute is RATE_LIMITED without evaluating the code`() =
        rateLimitsSixthAttempt()

    @Test
    fun `invalid body is BAD_REQUEST`() =
        rejectsInvalidBody()

    @Test
    fun `core built by the controller serves the hub of the server run`() = testApplication {
        val store = JsonPairedDeviceStore(InMemoryPairedDeviceStorage())
        val hub = BridgeStateHub()
        hub.submit(playingSample)
        mount(BridgeServerController.createCore("Pixel test", store, hub))
        val token = store.issue("PC-SALON").deviceToken
        val wsClient = createClient { install(WebSockets) }

        wsClient.webSocket("/api/v1/ws", request = { bearerAuth(token) }) {
            val snapshot = nextJson()
            assertEquals(hub.currentRevision, snapshot["revision"]?.jsonPrimitive?.long)
            assertEquals("aaaaaaaaaaa", snapshot["currentTrackId"]?.jsonPrimitive?.content)
        }
    }

    @Test
    fun `core built by the controller serves the library provider of the server run`() = testApplication {
        val store = JsonPairedDeviceStore(InMemoryPairedDeviceStorage())
        val library = object : LibraryProvider by LibraryProvider.EMPTY {
            override suspend fun songs(filter: SongFilter, sort: SongSort, reverse: Boolean, period: TopPeriod?): List<TrackDto> =
                listOf(libSong("abc", "From the provider"))
        }
        mount(BridgeServerController.createCore("Pixel test", store, BridgeStateHub(), libraryProvider = library))
        val token = store.issue("PC-SALON").deviceToken

        val response = client.get("/api/v1/library/songs") { bearerAuth(token) }

        assertEquals(HttpStatusCode.OK, response.status)
        val page = BridgeJson.parseToJsonElement(response.bodyAsText()).jsonObject
        assertEquals(1, page["total"]?.jsonPrimitive?.int)
        assertEquals("abc", page["items"]?.jsonArray?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content)
    }

    @Test
    fun `core built by the controller serves the audio library of the server run`() = testApplication {
        val store = JsonPairedDeviceStore(InMemoryPairedDeviceStorage())
        val audio = object : AudioLibrary {
            override suspend fun track(trackId: String): AudioTrackInfo? = AudioTrackInfo(200_000L).takeIf { trackId == "abcdefghijk" }
            override suspend fun open(trackId: String, quality: AudioQuality): AudioOpenResult = AudioOpenResult.NotFound
        }
        mount(BridgeServerController.createCore("Pixel test", store, BridgeStateHub(), audioLibrary = audio))
        val token = store.issue("PC-SALON").deviceToken

        val response = client.post("/api/v1/audio/abcdefghijk/url") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody("""{"quality":"high"}""")
        }

        assertEquals(HttpStatusCode.OK, response.status)
        val body = BridgeJson.parseToJsonElement(response.bodyAsText()).jsonObject
        assertEquals(200_000L, body["durationMs"]?.jsonPrimitive?.long)
    }

    @Test
    fun `QR offer from the controller carries the code the service core accepts`() =
        validatesControllerOffer()

    @Test
    fun `paired token opens the websocket and revocation closes it with 4003`() =
        closesRevokedSocket()

    // runBlocking: JUnit test entry point driving the real suspend start/stop of the CIO engine
    @Test
    fun `server falls back to the next port when the first one is taken`() = runBlocking {
        ServerSocket(0).use { occupied ->
            val taken = occupied.localPort
            val server = BridgeServer(BridgeServerCore(serverName = "Pixel test"), portCandidates = listOf(taken, 0))

            val bound = server.start("127.0.0.1")
            try {
                assertNotEquals(taken, bound)
                assertTrue(bound > 0)
            } finally {
                server.stop(BridgeStopCode.STOP_USER)
            }
        }
    }

    // --- Commands (contract §9) ---

    @Test
    fun `applied command answers applied, changed and revision`() = appliedCommand()

    @Test
    fun `each executor outcome maps to its HTTP status and error code`() = executorOutcomeMapping()

    @Test
    fun `invalid, oversized or unknown commands never reach the executor`() = invalidRequestsAreRejected()

    @Test
    fun `oversized command body streamed without Content-Length is BAD_REQUEST`() = oversizedStreamIsRejected()

    @Test
    fun `commands check the Bearer token before anything else`() = authenticationBeforeParsing()

    @Test
    fun `server without a player answers PLAYER_UNAVAILABLE and a stopping one SERVER_STOPPING`() = unavailableAndStopping()

    @Test
    fun `late error reaches the websocket without a revision`() = lateWebSocketError()
}
