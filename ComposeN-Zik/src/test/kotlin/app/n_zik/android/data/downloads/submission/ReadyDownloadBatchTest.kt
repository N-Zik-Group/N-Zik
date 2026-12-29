package app.n_zik.android.data.downloads.submission

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CompletionHandler
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.InternalForInheritanceCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReadyDownloadBatchTest {
    @OptIn(InternalForInheritanceCoroutinesApi::class)
    private class Signal(
        val source: CompletableDeferred<Boolean> = CompletableDeferred(),
    ) : Deferred<Boolean> by source {
        var registrations = 0
        var disposals = 0

        override fun invokeOnCompletion(handler: CompletionHandler): DisposableHandle {
            registrations++
            val handle = source.invokeOnCompletion(handler)
            return DisposableHandle {
                handle.dispose()
                disposals++
            }
        }
    }

    @Test
    fun `reverse completion registers each blocked track once and keeps its latest request`() = runTest {
        val ids = List(192) { "song-$it" }
        val signals = ids.associateWith { Signal() }
        val submitted = mutableListOf<String>()
        val batch = launch {
            forEachReadyDownload(ids + "ready" + "song-0:latest", { it.substringBefore(':') }, { submitted += it }) {
                signals[it]?.takeUnless { signal -> signal.isCompleted }
            }
        }
        testScheduler.runCurrent()
        assertEquals(listOf("ready"), submitted)
        var previousRegistrations = 0
        for (index in ids.indices.reversed()) {
            // The previous select registered one clause for every still-blocked ID per completion.
            previousRegistrations += index + 1
            signals.getValue(ids[index]).source.complete(true)
            testScheduler.runCurrent()
        }
        batch.join()
        assertEquals(listOf("ready") + ids.drop(1).reversed() + "song-0:latest", submitted)
        assertEquals(18_528, previousRegistrations)
        assertEquals(192, signals.values.sumOf { it.registrations })
        assertEquals(192, signals.values.sumOf { it.disposals })
    }

    @Test
    fun `tracks released during a suspended submission keep registration order`() = runTest {
        val ids = listOf("a", "b", "c")
        val signals = ids.associateWith { CompletableDeferred<Boolean>() }
        val gate = CompletableDeferred<Unit>()
        val submitted = mutableListOf<String>()
        val batch = launch {
            forEachReadyDownload(ids, { it }, {
                submitted += it
                if (it == "c") gate.await()
            }) { id -> signals.getValue(id).takeUnless { it.isCompleted } }
        }
        testScheduler.runCurrent()
        signals.getValue("c").complete(true)
        testScheduler.runCurrent()
        signals.getValue("b").complete(true)
        signals.getValue("a").complete(true)
        gate.complete(Unit)
        batch.join()
        assertEquals(listOf("c", "a", "b"), submitted)
    }

    @Test
    fun `rechecks use a new signal and caller cancellation detaches the remaining listeners`() = runTest {
        val reader = Signal()
        val removal = Signal()
        val other = Signal()
        val rejected = Signal()
        val pending = mutableMapOf("a" to reader, "b" to other, "c" to rejected)
        val batch = launch {
            forEachReadyDownload(pending.keys.toList(), { it }, { error("Unexpected submission") }, pending::get)
        }
        testScheduler.runCurrent()
        pending["a"] = removal
        reader.source.complete(true)
        rejected.source.complete(false)
        testScheduler.runCurrent()
        assertEquals(1, removal.registrations)
        assertEquals(1, rejected.disposals)
        batch.cancelAndJoin()
        assertTrue(batch.isCancelled)
        assertEquals(1, reader.disposals)
        assertEquals(1, removal.disposals)
        assertEquals(1, other.disposals)
        assertFalse(other.isCancelled)
        assertFalse(removal.isCancelled)
    }

    @Test
    fun `signal cancellation propagates and a submission failure also releases its peers`() = runTest {
        val cancelled = Signal()
        val peer = Signal()
        val batch = launch {
            forEachReadyDownload(listOf("a", "b"), { it }, { error("Unexpected submission") }) {
                if (it == "a") cancelled else peer
            }
        }
        testScheduler.runCurrent()
        cancelled.source.cancel()
        batch.join()
        assertTrue(batch.isCancelled)
        assertEquals(1, peer.disposals)

        val ready = Signal().also { it.source.complete(true) }
        var checks = 0
        val failure = runCatching {
            forEachReadyDownload(listOf("a", "b"), { it }, { error("Rejected") }) {
                if (it == "b") peer else if (checks++ == 0) ready else null
            }
        }
        assertEquals("Rejected", failure.exceptionOrNull()?.message)
        assertEquals(2, peer.disposals)
    }
}
