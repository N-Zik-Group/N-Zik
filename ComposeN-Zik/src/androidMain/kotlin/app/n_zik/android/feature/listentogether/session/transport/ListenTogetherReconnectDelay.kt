package app.n_zik.android.feature.listentogether.session.transport

private const val INITIAL_RECONNECT_DELAY_MS = 1000L // Start at 1 second
private const val MAX_RECONNECT_DELAY_MS = 120000L // Cap at 2 minutes

internal fun listenTogetherReconnectDelay(attempt: Int): Long {
    val exponentialDelay = INITIAL_RECONNECT_DELAY_MS * (2 shl (minOf(attempt - 1, 4)))
    val cappedDelay = minOf(exponentialDelay, MAX_RECONNECT_DELAY_MS)
    // Add 0-20% jitter to prevent thundering herd
    val jitter = (cappedDelay * 0.2 * Math.random()).toLong()
    return cappedDelay + jitter
}
