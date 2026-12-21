package app.n_zik.android.data.database.writes

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope

internal class SavedQueueWork(scope: () -> CoroutineScope) {
    private val queue by lazy {
        Channel<suspend () -> Unit>(Channel.UNLIMITED).also { queue ->
            scope().launch {
                for (work in queue) work()
            }
        }
    }

    fun enqueue(block: suspend () -> Unit) {
        queue.trySend(block).getOrThrow()
    }

    suspend fun <T> await(block: suspend () -> T): T {
        val completed = CompletableDeferred<T>()
        enqueue {
            if (completed.isActive) {
                runCatching { block() }
                    .fold(completed::complete, completed::completeExceptionally)
            }
        }
        try {
            return completed.await()
        } finally {
            completed.cancel()
        }
    }
}
