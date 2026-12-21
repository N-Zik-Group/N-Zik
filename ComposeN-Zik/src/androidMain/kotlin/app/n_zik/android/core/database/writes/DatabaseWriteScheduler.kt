package app.n_zik.android.core.database.writes

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import android.database.sqlite.SQLiteDatabaseLockedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.core.database.Database

/** Runs ordered write batches separately from Room's executors. */
internal class DatabaseWriteScheduler(
    private val database: Database,
    private val workScope: () -> CoroutineScope,
) {
    private class QueuedWriteContext : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<QueuedWriteContext>
    }

    // Separate from Room's executors: a batch can suspend on a Room DAO without holding
    // the executor needed to run its SQL. Keep submitted batches FIFO, including cleanup.
    private val writeQueue by lazy {
        Channel<suspend () -> Unit>(Channel.UNLIMITED).also { queue ->
            workScope().launch(QueuedWriteContext()) {
                for (work in queue) work()
            }
        }
    }

    fun submit(retries: Int, block: suspend Database.() -> Unit) {
        writeQueue.trySend {
            runCatching { runWithRetry(retries, block) }.onFailure { error ->
                if (error !is CancellationException) {
                    Timber.tag("Database").e(error, "Database write batch failed")
                }
            }
        }.getOrThrow()
    }

    suspend fun <T> await(retries: Int, block: suspend Database.() -> T): T {
        if (coroutineContext[QueuedWriteContext] != null) {
            return runWithRetry(retries, block)
        }
        val completed = CompletableDeferred<T>()
        writeQueue.trySend {
            runCatching { runWithRetry(retries, block) }
                .fold(completed::complete, completed::completeExceptionally)
        }.getOrThrow()
        return completed.await()
    }

    suspend fun <T> runWithRetry(retries: Int, block: suspend Database.() -> T): T {
        require(retries > 0) { "A database write batch requires at least one attempt" }
        var attempt = 1
        while (true) {
            check(!database.isClosed) { "The database is closed" }
            try {
                return block(database)
            } catch (error: SQLiteDatabaseLockedException) {
                if (attempt == retries) throw error
                delay(200L * attempt)
                attempt++
            }
        }
    }
}
