package app.n_zik.android.data.downloads.utils.progress

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/** Lets a transfer start wake the sampler while preserving its idle backoff. */
internal class DownloadProgressTicker {
    private val transferStarted = Channel<Unit>(Channel.CONFLATED)

    fun onTransferStarted() {
        transferStarted.trySend(Unit)
    }

    suspend fun awaitNextSample(active: Boolean) {
        withTimeoutOrNull(if (active) 1_000L else 5_000L) { transferStarted.receive() }
    }
}
