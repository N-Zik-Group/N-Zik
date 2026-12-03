package app.n_zik.android.playback.services

import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class DownloadResolutionRetryTest {
    @Test
    fun `worker interruption keeps the partial cache and resolves only once`() {
        val interrupted = InterruptedException()
        val inputs = listOf(interrupted, CancellationException("Worker interrupted").apply { initCause(interrupted) })
        for (error in inputs) {
            var resolves = 0
            val failure = assertThrows(IOException::class.java) {
                resolveDownloadWithRetry(
                    resolve = {
                        resolves++
                        throw error
                    },
                    beforeRetry = { throw AssertionError("Cache must be preserved") },
                    onFailure = { throw AssertionError("Interruption is not a resolution failure") },
                )
            }
            assertEquals(1, resolves)
            assertSame(error, failure.cause)
        }
    }

    @Test
    fun `coroutine cancellation does not trigger a retry`() {
        val cancellation = CancellationException("Cancelled")
        val failure = assertThrows(CancellationException::class.java) {
            resolveDownloadWithRetry(
                resolve = { throw cancellation },
                beforeRetry = { throw AssertionError("Cache must be preserved") },
                onFailure = { throw AssertionError("Cancellation is not a resolution failure") },
            )
        }
        assertSame(cancellation, failure)
    }

    @Test
    fun `a socket timeout still retries once`() {
        var resolves = 0
        val retries = mutableListOf<Throwable>()
        val timeout = SocketTimeoutException()

        val result = resolveDownloadWithRetry(
            resolve = { if (++resolves == 1) throw timeout else "resolved" },
            beforeRetry = { retries += it },
            onFailure = { throw AssertionError("The retry should succeed") },
        )

        assertEquals(2, resolves)
        assertEquals(listOf(timeout), retries)
        assertEquals("resolved", result)
    }
}
