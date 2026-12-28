package app.n_zik.android.feature.listentogether.session.transport

import app.n_zik.android.feature.listentogether.session.room.ListenTogetherSessionPreferences
import android.Manifest
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.protobuf.MessageLite
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.feature.settings.components.common.reset.resetListenTogetherSettingsDefaults
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.settings.DataStoreUtils
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ListenTogetherConnectionSettingsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val factory = mockk<WebSocket.Factory>()
    private val socket = mockk<WebSocket>(relaxed = true)
    private val request = slot<Request>()
    private val listener = slot<WebSocketListener>()
    private val roomServer = "https://rooms.example.com/first".toHttpUrl()
    private val otherServer = "https://rooms.example.com/second".toHttpUrl()
    private lateinit var client: ListenTogetherClient

    @Before
    fun setUp() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appTextResources() } returns context.resources
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(context) } returns true
        every { NetworkQualityHelper.observeConnection(context) } returns emptyFlow()
        every { factory.newWebSocket(capture(request), capture(listener)) } returns socket
        every { socket.send(any<ByteString>()) } returns true
    }

    @After
    fun tearDown() {
        if (::client.isInitialized) client.disconnect()
        unmockkObject(NetworkQualityHelper)
        unmockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
    }

    @Test
    fun `invalid saved address reaches error and a corrected address can connect`() {
        val invalid = " invalid wss://address "
        DataStoreUtils.saveString(context, ListenTogetherClient.PREF_SERVER_URL, invalid)
        startClient()

        client.connect()

        assertEquals(ConnectionState.ERROR, client.connectionState.value)
        assertEquals(invalid, DataStoreUtils.getString(context, ListenTogetherClient.PREF_SERVER_URL))
        verify(exactly = 0) { factory.newWebSocket(any(), any()) }

        DataStoreUtils.saveString(context, ListenTogetherClient.PREF_SERVER_URL, "wss://ROOMS.example.com:443/first")
        client.createRoom("Alice")

        assertEquals(ConnectionState.CONNECTING, client.connectionState.value)
        assertEquals(roomServer, request.captured.url)
    }

    @Test
    fun staleSocketCallbacksCannotMutateTheReplacementConnection() {
        val stale = mockk<WebSocket>(relaxed = true)
        every { factory.newWebSocket(capture(request), capture(listener)) } returnsMany listOf(stale, socket)
        DataStoreUtils.saveString(context, ListenTogetherClient.PREF_SERVER_URL, roomServer.toString())
        startClient()
        client.connect()
        val previous = listener.captured
        client.disconnect()
        client.connect()
        assertEquals(ConnectionState.CONNECTING, client.connectionState.value)

        val response = Response.Builder()
            .request(request.captured)
            .protocol(Protocol.HTTP_1_1)
            .code(101)
            .message("Switching Protocols")
            .build()
        previous.onOpen(stale, response)
        assertEquals(ConnectionState.CONNECTING, client.connectionState.value)
        openHandshake(roomServer)
        previous.onMessage(stale, ByteString.EMPTY)
        previous.onClosing(stale, 1000, "old")
        previous.onClosed(stale, 1000, "old")
        previous.onFailure(stale, IllegalStateException("old"), null)
        assertEquals(ConnectionState.CONNECTED, client.connectionState.value)
        verify(exactly = 0) { stale.close(1000, null) }
        verify(exactly = 0) { socket.close(any(), any()) }
    }

    @Test
    fun `room settings reset preserves the original recovery endpoint and credential`() {
        saveSession()
        DataStoreUtils.saveString(context, ListenTogetherClient.PREF_SERVER_URL, otherServer.toString())
        resetListenTogetherSettingsDefaults(context)
        startClient()

        client.connect()
        openHandshake(roomServer)

        assertEquals(roomServer, request.captured.url)
        assertEquals(otherServer.toString(), DataStoreUtils.getString(context, ListenTogetherClient.PREF_SERVER_URL))
        val codec = MessageCodec(true)
        verify(exactly = 1) {
            socket.send(match<ByteString> { frame ->
                val (type, payload) = codec.decode(frame.toByteArray())
                type == MessageTypes.RECONNECT && payload.contentEquals(ReconnectPayload("room-token").toByteArray())
            })
        }
    }

    @Test
    fun `recovery sends nothing when the handshake resolves to another endpoint`() {
        saveSession()
        startClient()

        client.connect()
        openHandshake(otherServer)

        verify(exactly = 0) { socket.send(any<ByteString>()) }
        verify { socket.cancel() }
        assertEquals(ConnectionState.ERROR, client.connectionState.value)
        assertTrue(client.hasPersistedSession)
    }

    @Test
    fun `older token without a server does not restore from the current setting`() {
        val prefs = DataStoreUtils.prefs(context)
        prefs.edit()
            .putString(ListenTogetherClient.PREF_SESSION_TOKEN, "legacy-token")
            .putString(ListenTogetherClient.PREF_ROOM_CODE, "ROOM")
            .putString(ListenTogetherClient.PREF_SESSION_TIMESTAMP, System.currentTimeMillis().toString())
            .putString(ListenTogetherClient.PREF_SERVER_URL, otherServer.toString())
            .apply()
        startClient()

        assertFalse(client.hasPersistedSession)
        client.connect()
        assertEquals(otherServer, request.captured.url)
    }

    private fun startClient() {
        client = ListenTogetherClient(context, factory)
        // The client loads preferences on its application scope outside the test coroutine scheduler.
        runBlocking { withTimeout(5_000) { client.persistedSessionLoaded.first { it } } }
    }

    @Test
    fun `host can retry pending requests after the socket refuses room commands`() {
        saveSession()
        startClient()
        assertFalse(client.transferHost("next-host"))
        client.connect()
        openHandshake(roomServer)
        receiveReconnect()
        val join = JoinRequestPayload.newBuilder().setUserId("guest").setUsername("Bob").build()
        val suggestion = SuggestionReceivedPayload.newBuilder().setSuggestionId("track").setFromUsername("Bob").build()
        receive(MessageTypes.JOIN_REQUEST, join)
        receive(MessageTypes.SUGGESTION_RECEIVED, suggestion)
        every { socket.send(any<ByteString>()) } returns false

        assertFalse(client.approveJoin("guest"))
        assertFalse(client.rejectJoin("guest"))
        assertFalse(client.approveSuggestion("track"))
        assertFalse(client.rejectSuggestion("track"))
        assertFalse(client.kickUser("guest"))
        assertFalse(client.transferHost("guest"))
        assertEquals(listOf(join), client.pendingJoinRequests.value)
        assertEquals(listOf(suggestion), client.pendingSuggestions.value)

        every { socket.send(any<ByteString>()) } returns true
        assertTrue(client.rejectJoin("guest"))
        assertTrue(client.approveSuggestion("track"))
        assertTrue(client.pendingJoinRequests.value.isEmpty())
        assertTrue(client.pendingSuggestions.value.isEmpty())
    }

    @Test
    fun `suggestions remain pending without notifications until the host enables automatic approval`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        saveSession()
        startClient()
        client.connect()
        openHandshake(roomServer)
        receiveReconnect()

        val pending = SuggestionReceivedPayload.newBuilder()
            .setSuggestionId("pending").setFromUsername("Bob").build()
        DataStoreUtils.saveBoolean(context, ListenTogetherClient.PREF_AUTO_APPROVE_SUGGESTIONS, false)
        receive(MessageTypes.SUGGESTION_RECEIVED, pending)
        assertEquals(listOf(pending), client.pendingSuggestions.value)

        val autoApproved = pending.toBuilder().setSuggestionId("auto").build()
        DataStoreUtils.saveBoolean(context, ListenTogetherClient.PREF_AUTO_APPROVE_SUGGESTIONS, true)
        receive(MessageTypes.SUGGESTION_RECEIVED, autoApproved)

        assertEquals(listOf(pending), client.pendingSuggestions.value)
        val codec = MessageCodec()
        verify(exactly = 1) {
            socket.send(match<ByteString> { frame ->
                val (type, payload) = codec.decode(frame.toByteArray())
                type == MessageTypes.APPROVE_SUGGESTION &&
                    payload.contentEquals(ApproveSuggestionPayload("auto").toByteArray())
            })
        }
    }

    @Test
    fun `blocked join requests stay hidden and accepted requests still emit for guests`() {
        saveSession()
        startClient()
        client.connect()
        openHandshake(roomServer)
        receiveReconnect()
        client.blockUser("Blocked")
        val blocked = JoinRequestPayload.newBuilder().setUserId("blocked").setUsername("Blocked").build()
        val valid = JoinRequestPayload.newBuilder().setUserId("valid").setUsername("Alice").build()

        // Wait for the first queued join event after subscribing before either frame.
        runBlocking {
            withTimeout(5_000) {
                val event = async(start = CoroutineStart.UNDISPATCHED) {
                    client.events.filterIsInstance<ListenTogetherEvent.JoinRequestReceived>().first()
                }
                receive(MessageTypes.JOIN_REQUEST, blocked)
                assertTrue(client.pendingJoinRequests.value.isEmpty())
                val codec = MessageCodec()
                verify(exactly = 1) {
                    socket.send(match<ByteString> { frame ->
                        val (type, payload) = codec.decode(frame.toByteArray())
                        type == MessageTypes.REJECT_JOIN && payload.contentEquals(
                            RejectJoinPayload(blocked.userId, LISTEN_TOGETHER_JOIN_BLOCKED_REASON).toByteArray(),
                        )
                    })
                }

                receiveReconnect(isHost = false)
                assertEquals(RoomRole.GUEST, client.role.value)
                receive(MessageTypes.JOIN_REQUEST, valid)

                assertEquals(ListenTogetherEvent.JoinRequestReceived(valid.userId, valid.username), event.await())
                assertEquals(listOf(valid), client.pendingJoinRequests.value)
            }
        }
    }

    private fun receiveReconnect(isHost: Boolean = true) {
        receive(MessageTypes.RECONNECTED, ReconnectedPayload.newBuilder()
            .setRoomCode("ROOM").setUserId("user").setIsHost(isHost).build())
    }

    private fun receive(type: String, payload: MessageLite) {
        val frame = MessageCodec().encode(type, payload)
        listener.captured.onMessage(socket, ByteString.of(*frame))
    }

    private fun saveSession() {
        ListenTogetherSessionPreferences(context).save(
            token = "room-token",
            roomCode = "ROOM",
            userId = "user",
            isHost = true,
            timestamp = System.currentTimeMillis(),
            serverUrl = roomServer,
        )
    }

    private fun openHandshake(serverUrl: HttpUrl) {
        val response = Response.Builder()
            .request(Request.Builder().url(serverUrl).build())
            .protocol(Protocol.HTTP_1_1)
            .code(101)
            .message("Switching Protocols")
            .build()
        listener.captured.onOpen(socket, response)
    }
}
