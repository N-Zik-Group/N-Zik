// Metrolist Project (C) 2026, licensed under GPL-3.0. See git history for contributors.

package app.n_zik.android.listentogether.transport

import java.util.concurrent.atomic.AtomicLong
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import app.n_zik.android.listentogether.PingPayload
import app.n_zik.android.listentogether.PongPayload

internal class ListenTogetherConnectionClock(private val scope: CoroutineScope) {
    private val serverClock = ServerClock(SystemClock::elapsedRealtime)
    private val pingSequence = AtomicLong(0L)
    private var pingJob: Job? = null

    fun startPings(sendPing: (PingPayload) -> Unit, refreshWakeLock: () -> Unit) {
        pingJob?.cancel()
        pingJob = scope.launch {
            runListenTogetherClockPings(
                sendPing = { sendPing(listenTogetherClockPing(pingSequence::incrementAndGet)) },
                refreshWakeLock = refreshWakeLock,
            )
        }
    }

    fun stopPings() {
        pingJob?.cancel()
        pingJob = null
    }

    fun reset() = serverClock.reset()

    fun now(): Long? = serverClock.now()

    fun positionAt(position: Long, effectiveAtServerTime: Long?, isPlaying: Boolean): Long =
        serverClock.positionAt(position, effectiveAtServerTime, isPlaying)

    fun recordPong(payload: PongPayload): Boolean =
        serverClock.recordPong(payload.clientTime, payload.serverReceiveTime, payload.serverSendTime)
}
