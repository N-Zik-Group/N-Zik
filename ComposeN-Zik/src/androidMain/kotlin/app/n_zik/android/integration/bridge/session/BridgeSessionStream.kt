package app.n_zik.android.integration.bridge.session

import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import timber.log.Timber
import app.n_zik.android.integration.bridge.server.BRIDGE_SERVER_TAG
import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeJson
import app.n_zik.android.integration.bridge.server.BridgeServerCore
import app.n_zik.android.bridge.state.BridgeServerMessage
import app.n_zik.android.integration.bridge.state.BridgeStateHub
import app.n_zik.android.bridge.state.PongMessage
import app.n_zik.android.bridge.state.encodeServerMessage

/** Outgoing frames buffered per session; beyond that a message is dropped (see [BridgeServerCore]). */
private const val OUTGOING_BUFFER = 64

/** How long a closing session may take to flush its queued frames before its last frame. */
private const val FLUSH_TIMEOUT_MS = 500L

/** Sends state frames, heartbeats, and pongs through one ordered writer. */
internal class BridgeSessionStream(
    private val session: DefaultWebSocketServerSession,
    val deviceId: String,
    private val stateHub: BridgeStateHub,
    private val heartbeatIntervalMs: Long,
    private val clock: () -> Long,
) {
    private val lock = Any()
    private val outgoing = Channel<String>(OUTGOING_BUFFER)
    private var detached = false
    private var subscription: BridgeStateHub.Subscription? = null
    private var writer: Job? = null
    private var heartbeat: Job? = null

    fun open() {
        synchronized(lock) {
            if (detached) return
            writer = session.launch {
                for (text in outgoing) session.send(Frame.Text(text))
            }
            val sub = stateHub.subscribe(::enqueue)
            subscription = sub
            heartbeat = session.launch {
                while (isActive) {
                    delay(heartbeatIntervalMs)
                    sub.sendHeartbeat()
                }
            }
        }
    }

    private fun enqueue(message: BridgeServerMessage) {
        if (outgoing.trySend(encodeServerMessage(message)).isFailure && !outgoing.isClosedForSend) {
            Timber.tag(BRIDGE_SERVER_TAG).w("Outgoing buffer full, dropping a ${message::class.simpleName}")
        }
    }

    /** Handles the contract’s ping and snapshot requests. */
    fun handleClientFrame(frame: Frame) {
        val receivedAt = clock()
        val text = (frame as? Frame.Text)?.readText() ?: return
        val message = runCatching { BridgeJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
        when ((message["type"] as? JsonPrimitive)?.contentOrNull) {
            BridgeContract.TYPE_PING -> {
                val clientTimeMs = (message["clientTimeMs"] as? JsonPrimitive)?.longOrNull ?: return
                enqueue(PongMessage(clientTimeMs, serverReceiveTimeMs = receivedAt, serverSendTimeMs = clock()))
            }
            BridgeContract.TYPE_REQUEST_SNAPSHOT -> synchronized(lock) { subscription }?.sendSnapshot()
        }
    }

    /** Flushes queued messages before the server sends its closing frame. */
    suspend fun detach() {
        val pendingWriter = synchronized(lock) {
            if (detached) return
            detached = true
            subscription?.cancel()
            heartbeat?.cancel()
            outgoing.close()
            writer
        } ?: return
        if (withTimeoutOrNull(FLUSH_TIMEOUT_MS) { pendingWriter.join() } == null) pendingWriter.cancelAndJoin()
    }
}
