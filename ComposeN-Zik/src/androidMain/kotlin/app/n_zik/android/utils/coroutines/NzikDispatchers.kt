package app.n_zik.android.utils.coroutines

import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import timber.log.Timber

/** Owns the app's process-lifetime dispatchers. Callers must never close them. */
object NzikDispatchers {

    /** Main-thread UI, gestures and ExoPlayer access. */
    val UI: MainCoroutineDispatcher = Dispatchers.Main

    /** Dispatches work owned by an existing framework looper. */
    internal fun forLooper(looper: Looper): MainCoroutineDispatcher =
        Handler(looper).asCoroutineDispatcher().immediate

    /** Serializes audio and playback work outside ExoPlayer's UI-thread API. */
    val PLAYBACK: CoroutineDispatcher by lazy {
        Executors.newSingleThreadExecutor(namedThreadFactory("nzik-playback")).asCoroutineDispatcher()
    }

    /** Serializes FFT capture for each shared native visualizer session. */
    val VISUALIZER: CoroutineDispatcher by lazy {
        Executors.newSingleThreadExecutor(namedThreadFactory("nzik-visualizer")).asCoroutineDispatcher()
    }

    /** Keeps CPU-bound media work independent of visualizer capture and disk or network I/O. */
    val MEDIA: CoroutineDispatcher by lazy {
        Executors.newFixedThreadPool(2, indexedThreadFactory("nzik-media")).asCoroutineDispatcher()
    }

    /** Network and disk I/O. */
    val DATA: CoroutineDispatcher = Dispatchers.IO

    /** Gives Room queries a named pool without exposing its shutdown API. */
    val ROOM_QUERY_EXECUTOR: Executor by lazy {
        val pool = Executors.newFixedThreadPool(4, indexedThreadFactory("nzik-room-query"))
        Executor { runnable -> pool.execute(runnable) }
    }

    /** Gives Room transactions a separate named pool. */
    val ROOM_TX_EXECUTOR: Executor by lazy {
        val pool = Executors.newFixedThreadPool(4, indexedThreadFactory("nzik-room-tx"))
        Executor { runnable -> pool.execute(runnable) }
    }

    /** Creates a caller-owned scope that logs child failures without cancelling siblings. */
    fun fireAndForget(dispatcher: CoroutineDispatcher): CoroutineScope =
        CoroutineScope(dispatcher + SupervisorJob() + fireAndForgetExceptionHandler)

    /** Preserves the supplied context's parent job and logs unhandled child failures. */
    fun fireAndForget(context: CoroutineContext): CoroutineScope =
        CoroutineScope(context + (context[Job] ?: SupervisorJob()) + fireAndForgetExceptionHandler)

    /** Isolates child failures while inheriting the parent's dispatcher and cancellation. */
    internal fun supervisedChildScope(parent: CoroutineScope): CoroutineScope {
        val context = parent.coroutineContext
        return CoroutineScope(context + SupervisorJob(context[Job]))
    }

    private val fireAndForgetExceptionHandler = CoroutineExceptionHandler { context, e ->
        // Name + dispatcher identify the failing site for this shared handler.
        Timber.tag("FireAndForget").e(
            e,
            "Unhandled exception in fire-and-forget scope (name=%s, dispatcher=%s)",
            context[CoroutineName]?.name,
            context[ContinuationInterceptor],
        )
    }

    private fun namedThreadFactory(name: String) = ThreadFactory { runnable ->
        Thread(runnable, name).apply { isDaemon = true }
    }

    private fun indexedThreadFactory(prefix: String): ThreadFactory {
        val counter = AtomicInteger(1)
        return ThreadFactory { runnable ->
            Thread(runnable, "$prefix-${counter.getAndIncrement()}").apply { isDaemon = true }
        }
    }
}
