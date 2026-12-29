package app.n_zik.android.data.downloads.submission

import java.util.TreeMap

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private class WaitingDownload<T>(val item: T, val signal: Deferred<*>) {
    var listener: DisposableHandle? = null
}

/** Recheck a released track in case the reader started a removal before finishing. */
internal suspend fun <T> forEachReadyDownload(
    items: List<T>,
    idOf: (T) -> String,
    submit: suspend (T) -> Unit,
    waitFor: (String) -> Deferred<*>?,
) {
    val pending = linkedMapOf<String, WaitingDownload<T>>()
    suspend fun offer(id: String, item: T) {
        currentCoroutineContext().ensureActive()
        val signal = waitFor(id)
        if (signal == null) submit(item) else pending[id] = WaitingDownload(item, signal)
    }

    for (item in items) offer(idOf(item), item)
    if (pending.isEmpty()) return

    // At most one completion per pending ID can be queued before its next check.
    val ready = Channel<Pair<Long, String>>(pending.size)
    val completed = TreeMap<Long, String>()
    var sequence = 0L
    fun listen(id: String, entry: WaitingDownload<T>) {
        val order = sequence++
        entry.listener = entry.signal.invokeOnCompletion { ready.trySend(order to id) }
    }

    suspend fun nextId(): String {
        // A suspended wait takes the first signal. Already completed signals keep registration order.
        while (true) {
            val (order, id) = ready.tryReceive().getOrNull() ?: break
            completed[order] = id
        }
        return completed.pollFirstEntry()?.value ?: ready.receive().second
    }

    try {
        for ((id, entry) in pending) listen(id, entry)
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val id = nextId()
            val entry = pending.remove(id) ?: continue
            entry.listener?.dispose()
            if (entry.signal.await() != false) {
                offer(id, entry.item)
                pending[id]?.let { listen(id, it) }
            }
        }
    } finally {
        pending.values.forEach { it.listener?.dispose() }
        ready.cancel()
    }
}
