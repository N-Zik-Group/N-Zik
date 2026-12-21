package app.n_zik.android.listentogether.transport

import android.os.SystemClock
import kotlinx.coroutines.delay
import app.n_zik.android.listentogether.PingPayload

private const val PING_INTERVAL_MS = 25000L
private const val INITIAL_PING_INTERVAL_MS = 250L

internal suspend fun runListenTogetherClockPings(sendPing: () -> Unit, refreshWakeLock: () -> Unit) {
    repeat(3) {
        sendPing()
        delay(INITIAL_PING_INTERVAL_MS)
    }
    while (true) {
        // Refresh the lock before each periodic ping so it stays held with the screen off.
        refreshWakeLock()
        sendPing()
        delay(PING_INTERVAL_MS)
    }
}

internal fun listenTogetherClockPing(nextSequence: () -> Long): PingPayload =
    PingPayload(clientTime = SystemClock.elapsedRealtime(), sequence = nextSequence())
