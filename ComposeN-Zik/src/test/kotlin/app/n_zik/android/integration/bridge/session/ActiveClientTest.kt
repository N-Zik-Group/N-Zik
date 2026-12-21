package app.n_zik.android.integration.bridge.session

import java.io.ByteArrayInputStream
import java.net.Socket

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.server.application.install
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.bridge.ActiveDevice
import app.n_zik.android.bridge.AudioQuality
import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeJson
import app.n_zik.android.bridge.BridgeStopCode
import app.n_zik.android.bridge.pairing.IssuedDevice
import app.n_zik.android.bridge.state.TrackLike
import app.n_zik.android.integration.bridge.BridgeServer
import app.n_zik.android.integration.bridge.audio.AudioByteSource
import app.n_zik.android.integration.bridge.audio.AudioLibrary
import app.n_zik.android.integration.bridge.audio.AudioOpenResult
import app.n_zik.android.integration.bridge.audio.AudioStream
import app.n_zik.android.integration.bridge.audio.AudioTrackInfo
import app.n_zik.android.integration.bridge.audio.asAudioStream
import app.n_zik.android.integration.bridge.command.BridgeCommand
import app.n_zik.android.integration.bridge.command.BridgeCommandExecutor
import app.n_zik.android.integration.bridge.command.CommandResult
import app.n_zik.android.integration.bridge.library.ArtworkResult
import app.n_zik.android.integration.bridge.library.LibraryProvider
import app.n_zik.android.integration.bridge.network.BridgeWebSocketHandshakeFixture.rawUpgrade
import app.n_zik.android.integration.bridge.pairing.InMemoryPairedDeviceStorage
import app.n_zik.android.integration.bridge.pairing.JsonPairedDeviceStore
import app.n_zik.android.integration.bridge.server.BridgeServerCore
import app.n_zik.android.integration.bridge.state.BridgeStateHub

private const val TRACK = "abcdefghijk"
private val AUDIO_BYTES = ByteArray(1_000) { it.toByte() }

/** Contract §6.1, §6.2, §6.4 and §8.4: one remote client at a time, session replacement and kick. */
class ActiveClientTest {

    internal val store = JsonPairedDeviceStore(InMemoryPairedDeviceStorage())
    internal val deviceA: IssuedDevice = store.issue("PC-A")
    internal val deviceB: IssuedDevice = store.issue("PC-B")
    internal val hub = BridgeStateHub()

    private class RecordingExecutor : BridgeCommandExecutor {
        val received = mutableListOf<BridgeCommand>()
        override suspend fun execute(command: BridgeCommand): CommandResult {
            received += command
            return CommandResult.Applied(changed = false, revision = 0)
        }
    }

    private val executor = RecordingExecutor()

    private val audio = object : AudioLibrary {
        override suspend fun track(trackId: String): AudioTrackInfo? = AudioTrackInfo(200_000L).takeIf { trackId == TRACK }
        override suspend fun open(trackId: String, quality: AudioQuality): AudioOpenResult =
            AudioOpenResult.Ready(object : AudioByteSource {
                override val length = AUDIO_BYTES.size.toLong()
                override val contentType = "audio/webm"
                override suspend fun openStream(position: Long, length: Long): AudioStream =
                    ByteArrayInputStream(AUDIO_BYTES, position.toInt(), length.toInt()).asAudioStream()
            })
    }

    internal fun newCore(
        pingTimeoutMs: Long = BridgeContract.PING_TIMEOUT_MS,
        libraryProvider: LibraryProvider = LibraryProvider.EMPTY,
    ) = BridgeServerCore(
        serverName = "Pixel test",
        deviceStore = store,
        stateHub = hub,
        pingTimeoutMs = pingTimeoutMs,
        commandExecutor = executor,
        audioLibrary = audio,
        libraryProvider = libraryProvider,
        // Host JVM tests have no Android device ABI for the metadata feature probe.
        featuresProvider = { BridgeContract.features(ffmpegAvailable = false) },
    )

    internal fun ApplicationTestBuilder.mount(core: BridgeServerCore = newCore()): BridgeServerCore =
        core.also { c -> application { c.install(this) } }

    internal fun ApplicationTestBuilder.wsClient(): HttpClient = createClient { install(WebSockets) }

    internal suspend fun HttpClient.openSession(token: String): DefaultClientWebSocketSession =
        webSocketSession("/api/v1/ws") { bearerAuth(token) }

    internal suspend fun DefaultClientWebSocketSession.nextJson(): JsonObject =
        withTimeout(5_000) { BridgeJson.parseToJsonElement((incoming.receive() as Frame.Text).readText()).jsonObject }

    internal fun JsonObject.type(): String? = this["type"]?.jsonPrimitive?.content

    internal suspend fun ApplicationTestBuilder.librarySongs(token: String?): HttpResponse =
        client.get("/api/v1/library/songs") { token?.let { bearerAuth(it) } }

    private suspend fun ApplicationTestBuilder.forge(token: String): HttpResponse =
        client.post("/api/v1/audio/$TRACK/url") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody("""{"quality":"high"}""")
        }

    internal suspend fun ApplicationTestBuilder.forgedPath(token: String): String {
        val response = forge(token)
        assertEquals(HttpStatusCode.OK, response.status)
        val url = BridgeJson.parseToJsonElement(response.bodyAsText()).jsonObject["url"]?.jsonPrimitive?.content
        return Url(requireNotNull(url)).encodedPathAndQuery
    }

    internal fun json(response: String): JsonObject = BridgeJson.parseToJsonElement(response).jsonObject

    /** Asserts the `409 CONFLICT_ACTIVE_CLIENT` of contract §3 naming [active] as the holder. */
    internal suspend fun assertConflict(response: HttpResponse, active: IssuedDevice, activeName: String) {
        assertConflict(response.status.value, response.bodyAsText(), active, activeName)
    }

    internal fun assertConflict(status: Int, text: String, active: IssuedDevice, activeName: String) {
        assertEquals(409, status)
        val body = json(text)
        assertEquals("CONFLICT_ACTIVE_CLIENT", body["code"]?.jsonPrimitive?.content)
        assertNotNull(body["message"])
        val device = body["activeDevice"]?.jsonObject
        assertEquals(active.deviceId, device?.get("deviceId")?.jsonPrimitive?.content)
        assertEquals(activeName, device?.get("deviceName")?.jsonPrimitive?.content)
    }

    internal suspend fun awaitNoActive(core: BridgeServerCore) {
        withTimeout(5_000) { while (core.activeDevice.value != null || core.sessionCount != 0) delay(10) }
    }

    @Test
    fun `first session becomes active and starts with its snapshot`() = testApplication {
        val core = mount()

        val session = wsClient().openSession(deviceA.deviceToken)

        assertEquals("snapshot", session.nextJson().type())
        assertEquals(ActiveDevice(deviceA.deviceId, "PC-A"), core.activeDevice.value)
        session.close()
    }

    @Test
    fun `another device is refused the websocket with 409 naming the active one`() = testApplication {
        val core = mount()
        val ws = wsClient()
        val sessionA = ws.openSession(deviceA.deviceToken)
        assertEquals("snapshot", sessionA.nextJson().type())

        assertNotNull(runCatching { ws.openSession(deviceB.deviceToken) }.exceptionOrNull())

        assertEquals(1, core.sessionCount)
        assertEquals(deviceA.deviceId, core.activeDevice.value?.deviceId)
        sessionA.close()
    }

    @Test
    fun `another device gets the same 409 on every Bearer route and nothing is processed`() = testApplication {
        mount()
        val sessionA = wsClient().openSession(deviceA.deviceToken)
        assertEquals("snapshot", sessionA.nextJson().type())
        val tokenB = deviceB.deviceToken

        assertConflict(librarySongs(tokenB), deviceA, "PC-A")
        assertConflict(client.get("/api/v1/library/playlists") { bearerAuth(tokenB) }, deviceA, "PC-A")
        assertConflict(client.get("/api/v1/artwork/$TRACK") { bearerAuth(tokenB) }, deviceA, "PC-A")
        assertConflict(forge(tokenB), deviceA, "PC-A")
        // Even an invalid body or an unknown command is answered 409 before anything else
        val command = client.post("/api/v1/player/play") {
            bearerAuth(tokenB)
            contentType(ContentType.Application.Json)
            setBody("{not json")
        }
        assertConflict(command, deviceA, "PC-A")
        assertConflict(client.post("/api/v1/player/stop") { bearerAuth(tokenB) }, deviceA, "PC-A")
        assertTrue(executor.received.isEmpty())
        sessionA.close()
    }

    @Test
    fun `the active device's own Bearer requests are processed normally`() = testApplication {
        mount()
        val sessionA = wsClient().openSession(deviceA.deviceToken)
        assertEquals("snapshot", sessionA.nextJson().type())

        assertEquals(HttpStatusCode.OK, librarySongs(deviceA.deviceToken).status)
        val command = client.post("/api/v1/player/play") {
            bearerAuth(deviceA.deviceToken)
            contentType(ContentType.Application.Json)
            setBody("{}")
        }
        assertEquals(HttpStatusCode.OK, command.status)
        assertEquals(HttpStatusCode.OK, forge(deviceA.deviceToken).status)
        assertEquals(1, executor.received.size)
        sessionA.close()
    }

    @Test
    fun `without a session every paired device reaches the Bearer routes`() = testApplication {
        mount()

        assertEquals(HttpStatusCode.OK, librarySongs(deviceA.deviceToken).status)
        assertEquals(HttpStatusCode.OK, librarySongs(deviceB.deviceToken).status)
        assertEquals(HttpStatusCode.OK, forge(deviceB.deviceToken).status)
    }

    @Test
    fun `authentication is answered 401 before the active-client rule`() = testApplication {
        mount()
        val sessionA = wsClient().openSession(deviceA.deviceToken)
        assertEquals("snapshot", sessionA.nextJson().type())

        val missing = librarySongs(null)
        assertEquals(HttpStatusCode.Unauthorized, missing.status)
        assertEquals("UNAUTHORIZED", json(missing.bodyAsText())["code"]?.jsonPrimitive?.content)
        val revoked = librarySongs("unknown-token")
        assertEquals(HttpStatusCode.Unauthorized, revoked.status)
        assertEquals("DEVICE_REVOKED", json(revoked.bodyAsText())["code"]?.jsonPrimitive?.content)
        sessionA.close()
    }

    @Test
    fun `library artwork and writes authenticate before accessing the provider or parsing the body`() = testApplication {
        val artwork = byteArrayOf(1, 2, 3)
        val providerCalls = mutableListOf<String>()
        val library = object : LibraryProvider by LibraryProvider.EMPTY {
            override suspend fun playlistArtwork(playlistId: Long): ArtworkResult {
                providerCalls += "artwork:$playlistId"
                return ArtworkResult.Image(artwork, "image/png")
            }

            override suspend fun setSongLike(songId: String, state: TrackLike): TrackLike {
                providerCalls += "like:$songId"
                return state
            }
        }
        mount(newCore(libraryProvider = library))
        val session = wsClient().openSession(deviceA.deviceToken)
        assertEquals("snapshot", session.nextJson().type())
        val coverPath = "/api/v1/library/playlists/7/artwork"
        val likePath = "/api/v1/library/songs/$TRACK/like"
        try {
            val missing = client.get(coverPath)
            assertEquals(HttpStatusCode.Unauthorized, missing.status)
            assertEquals("UNAUTHORIZED", json(missing.bodyAsText())["code"]?.jsonPrimitive?.content)
            val revoked = client.post(likePath) {
                bearerAuth("revoked-token")
                setBody("{")
            }
            assertEquals(HttpStatusCode.Unauthorized, revoked.status)
            assertEquals("DEVICE_REVOKED", json(revoked.bodyAsText())["code"]?.jsonPrimitive?.content)
            assertConflict(client.get(coverPath) { bearerAuth(deviceB.deviceToken) }, deviceA, "PC-A")
            assertConflict(
                client.post(likePath) {
                    bearerAuth(deviceB.deviceToken)
                    setBody("{")
                },
                deviceA,
                "PC-A",
            )
            assertTrue(providerCalls.isEmpty())

            val invalid = client.post(likePath) {
                bearerAuth(deviceA.deviceToken)
                setBody("{")
            }
            assertEquals(HttpStatusCode.BadRequest, invalid.status)
            assertTrue(providerCalls.isEmpty())
            val cover = client.get(coverPath) { bearerAuth(deviceA.deviceToken) }
            assertEquals(HttpStatusCode.OK, cover.status)
            assertEquals("image/png", cover.headers[HttpHeaders.ContentType])
            assertEquals(BridgeContract.ARTWORK_CACHE_CONTROL, cover.headers[HttpHeaders.CacheControl])
            assertTrue(artwork.contentEquals(cover.readRawBytes()))
            val like = client.post(likePath) {
                bearerAuth(deviceA.deviceToken)
                setBody("""{"state":"liked"}""")
            }
            assertEquals(HttpStatusCode.OK, like.status)
            assertEquals("liked", json(like.bodyAsText())["state"]?.jsonPrimitive?.content)
            assertEquals(listOf("artwork:7", "like:$TRACK"), providerCalls)
        } finally {
            session.close()
        }
    }

    // runBlocking: JUnit test entry point driving the real suspend start/stop of the CIO engine
    @Test
    fun `websocket upgrade is refused before the upgrade, 401 first, then 409 with the active device`() = runBlocking {
        val core = newCore()
        val server = BridgeServer(core, portCandidates = listOf(0))
        val port = server.start("127.0.0.1")
        val sockets = mutableListOf<Socket>()
        try {
            val (socketA, accepted) = rawUpgrade(port, deviceA.deviceToken)
            sockets += socketA
            assertEquals(101, accepted.status)
            assertEquals(ActiveDevice(deviceA.deviceId, "PC-A"), core.activeDevice.value)

            val (socketB, conflict) = rawUpgrade(port, deviceB.deviceToken)
            sockets += socketB
            assertConflict(conflict.status, conflict.body, deviceA, "PC-A")

            val (socketNoToken, missing) = rawUpgrade(port, null)
            sockets += socketNoToken
            assertEquals(401, missing.status)
            assertEquals("UNAUTHORIZED", json(missing.body)["code"]?.jsonPrimitive?.content)
            val (socketUnknown, revoked) = rawUpgrade(port, "unknown-token")
            sockets += socketUnknown
            assertEquals(401, revoked.status)
            assertEquals("DEVICE_REVOKED", json(revoked.body)["code"]?.jsonPrimitive?.content)

            // Refused upgrades leave the active session untouched
            assertEquals(deviceA.deviceId, core.activeDevice.value?.deviceId)
            assertEquals(1, core.sessionCount)
        } finally {
            sockets.forEach { runCatching { it.close() } }
            server.stop(BridgeStopCode.STOP_USER)
        }
    }

    @Test
    fun `public routes and audio delivery are outside the 409 rule`() = testApplication {
        mount()
        // Forged by B while no session is active, played after A took the session
        val pathB = forgedPath(deviceB.deviceToken)
        val sessionA = wsClient().openSession(deviceA.deviceToken)
        assertEquals("snapshot", sessionA.nextJson().type())

        assertEquals(HttpStatusCode.OK, client.get("/api/v1/meta").status)
        val validate = client.post("/api/v1/pairing/validate") {
            contentType(ContentType.Application.Json)
            setBody("""{"code":"ABCDEF","requestId":null,"deviceName":"PC-C"}""")
        }
        assertEquals("PAIRING_REJECTED", json(validate.bodyAsText())["code"]?.jsonPrimitive?.content)
        assertEquals(HttpStatusCode.OK, client.get(pathB).status)
        sessionA.close()
    }

    // runBlocking: JUnit test entry point driving the real suspend start/stop of the CIO engine
    @Test
    fun `simultaneous upgrades of different devices let exactly one win, the others get 409 naming it`() =
        simultaneousUpgrades()

    @Test
    fun `an upgrade that never happens frees the session it claimed`() = abandonedUpgrade()

    @Test
    fun `same device reconnecting replaces its session with 4000 and the new one gets the snapshot`() =
        reconnectReplacesSession()

    @Test
    fun `closing the active session frees it for another device`() = closeFreesSession()

    @Test
    fun `a 4008 ping timeout frees the session`() = timeoutFreesSession()

    @Test
    fun `a 4003 revocation frees the session`() = revocationFreesSession()

    @Test
    fun `kick closes with 4001, frees the session and keeps the pairing`() = kickFreesSession()

    @Test
    fun `kick invalidates the URLs forged before it, not those forged after a reconnection`() = kickInvalidatesOldUrls()

    @Test
    fun `kick of a device without the session does nothing`() = kickOfInactiveDevice()

    @Test
    fun `stopping the server frees the session`() = stopFreesSession()

    @Test
    fun `controller exposes the active device and kicks it`() = controllerKick()
}
