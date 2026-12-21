package app.n_zik.android.integration.bridge

import java.net.ServerSocket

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
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.bridge.AudioQuality
import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeErrorCode
import app.n_zik.android.bridge.BridgeJson
import app.n_zik.android.bridge.BridgeStopCode
import app.n_zik.android.bridge.state.TrackDto
import app.n_zik.android.integration.bridge.audio.AudioLibrary
import app.n_zik.android.integration.bridge.audio.AudioOpenResult
import app.n_zik.android.integration.bridge.audio.AudioTrackInfo
import app.n_zik.android.integration.bridge.command.appliedCommand
import app.n_zik.android.integration.bridge.command.authenticationBeforeParsing
import app.n_zik.android.integration.bridge.command.executorOutcomeMapping
import app.n_zik.android.integration.bridge.command.invalidRequestsAreRejected
import app.n_zik.android.integration.bridge.command.lateWebSocketError
import app.n_zik.android.integration.bridge.command.oversizedStreamIsRejected
import app.n_zik.android.integration.bridge.command.unavailableAndStopping
import app.n_zik.android.integration.bridge.library.LibraryProvider
import app.n_zik.android.integration.bridge.library.SongFilter
import app.n_zik.android.integration.bridge.library.SongSort
import app.n_zik.android.integration.bridge.library.TopPeriod
import app.n_zik.android.integration.bridge.library.libSong
import app.n_zik.android.integration.bridge.pairing.AuthResult
import app.n_zik.android.integration.bridge.pairing.DeviceAuthenticator
import app.n_zik.android.integration.bridge.pairing.InMemoryPairedDeviceStorage
import app.n_zik.android.integration.bridge.pairing.JsonPairedDeviceStore
import app.n_zik.android.integration.bridge.pairing.closesRevokedSocket
import app.n_zik.android.integration.bridge.pairing.rateLimitsSixthAttempt
import app.n_zik.android.integration.bridge.pairing.rejectsClosedPairing
import app.n_zik.android.integration.bridge.pairing.rejectsInvalidBody
import app.n_zik.android.integration.bridge.pairing.rejectsWrongUnboundOrReplayedRequest
import app.n_zik.android.integration.bridge.pairing.validatesBoundQr
import app.n_zik.android.integration.bridge.pairing.validatesControllerOffer
import app.n_zik.android.integration.bridge.pairing.validatesManualCode
import app.n_zik.android.integration.bridge.server.BridgeServerController
import app.n_zik.android.integration.bridge.server.BridgeServerCore
import app.n_zik.android.integration.bridge.state.BridgeStateHub
import app.n_zik.android.integration.bridge.state.answerSnapshotRequest
import app.n_zik.android.integration.bridge.state.closeSilentClient
import app.n_zik.android.integration.bridge.state.echoClientPing
import app.n_zik.android.integration.bridge.state.ignoreInvalidClientMessages
import app.n_zik.android.integration.bridge.state.keepRevisionOnHeartbeat
import app.n_zik.android.integration.bridge.state.playingSample
import app.n_zik.android.integration.bridge.state.sendConsecutiveDeltas
import app.n_zik.android.integration.bridge.state.sendEmptySnapshot
import app.n_zik.android.integration.bridge.state.sendInitialSnapshot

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
    fun `route failure before responding returns an INTERNAL_ERROR envelope`() = testApplication {
        application {
            BridgeServerCore(serverName = "Pixel test").install(this)
            routing {
                get("/fail-before-response") { error("Route failed before responding") }
            }
        }

        val response = client.get("/fail-before-response")

        assertEquals(HttpStatusCode.InternalServerError, response.status)
        assertEquals(BridgeErrorCode.INTERNAL_ERROR, errorCode(response.bodyAsText()))
    }

    @Test
    fun `route failure after committing a response preserves the status and body`() = testApplication {
        application {
            BridgeServerCore(serverName = "Pixel test").install(this)
            routing {
                get("/fail-after-response") {
                    call.respondText("Committed response", status = HttpStatusCode.Accepted)
                    error("Route failed after responding")
                }
            }
        }

        val response = client.get("/fail-after-response")

        assertEquals(HttpStatusCode.Accepted, response.status)
        assertEquals("Committed response", response.bodyAsText())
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
    fun `first message is the snapshot at the current revision`() = sendInitialSnapshot()

    @Test
    fun `empty player gives an empty snapshot`() = sendEmptySnapshot()

    @Test
    fun `ping gets an immediate pong with the client time copied`() = echoClientPing()

    @Test
    fun `requestSnapshot is answered with a snapshot at the current revision`() = answerSnapshotRequest()

    @Test
    fun `player changes are pushed as consecutive deltas`() = sendConsecutiveDeltas()

    @Test
    fun `heartbeat carries the current revision without incrementing it`() = keepRevisionOnHeartbeat()

    @Test
    fun `silent client is closed with 4008 PING_TIMEOUT`() = closeSilentClient()

    @Test
    fun `unknown or invalid client messages are ignored but keep the session alive`() = ignoreInvalidClientMessages()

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
