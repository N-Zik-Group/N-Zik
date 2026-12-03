package app.n_zik.android.playback.services

import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import io.mockk.mockk
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class DownloadResolutionRetryTest {
    @Test
    fun `the CDN refresh budget is shared across opens of the same download job`() {
        val retry = DownloadCdnRetry()
        val rejected = httpResponse(403)
        val events = mutableListOf<String>()
        val result = retry.open(
            position = 0L,
            hasCachedSpans = { false },
            open = {
                if (events.isEmpty()) {
                    events += "old URL"
                    throw rejected
                }
                events += "new URL"
                123L
            },
            beforeRefresh = { events += "refresh" },
        )
        assertEquals(123L, result)
        assertEquals(listOf("old URL", "refresh", "new URL"), events)

        assertSame(rejected, assertThrows(IOException::class.java) {
            retry.open(
                position = 0L,
                hasCachedSpans = { false },
                open = { throw rejected },
                beforeRefresh = { throw AssertionError("A download can refresh once") },
            )
        })
    }

    @Test
    fun `the CDN refresh skips a blocked retry and propagates cancellation`() {
        val retry = DownloadCdnRetry()
        val blocked = listOf(
            Triple(httpResponse(410), 0L, true),
            Triple(httpResponse(416), 32L, false),
            Triple(httpResponse(404), 0L, false),
        )
        for ((rejected, position, hasSpans) in blocked) {
            assertSame(rejected, assertThrows(IOException::class.java) {
                retry.open(
                    position = position,
                    hasCachedSpans = { hasSpans },
                    open = { throw rejected },
                    beforeRefresh = { throw AssertionError("The rejected open cannot be retried") },
                )
            })
        }
        val cancellation = CancellationException("Worker cancelled")
        assertSame(cancellation, assertThrows(CancellationException::class.java) {
            retry.open(
                position = 0L,
                hasCachedSpans = { throw AssertionError("Cancellation cannot refresh a URL") },
                open = { throw cancellation },
                beforeRefresh = { throw AssertionError("Cancellation cannot refresh a URL") },
            )
        })
    }

    @Test
    fun `a second CDN rejection is returned even if the status changes`() {
        var opens = 0
        val terminal = httpResponse(416)
        val retry = DownloadCdnRetry()
        val failure = assertThrows(IOException::class.java) {
            retry.open(
                position = 0L,
                hasCachedSpans = { false },
                open = { throw if (++opens == 1) httpResponse(410) else terminal },
                beforeRefresh = {},
            )
        }
        assertSame(terminal, failure)
        assertEquals(2, opens)
        assertSame(terminal, assertThrows(IOException::class.java) {
            retry.open(
                position = 0L,
                hasCachedSpans = { false },
                open = { throw AssertionError("A Media3 retry cannot resolve a third URL") },
                beforeRefresh = {},
            )
        })
    }

    private fun httpResponse(code: Int) = HttpDataSource.InvalidResponseCodeException(
        code, null, null, emptyMap(), mockk<DataSpec>(relaxed = true), ByteArray(0),
    )

    @Test
    fun `partial audio can resume only with the same known representation`() {
        requireMatchingDownloadRepresentation(false, null, "high")
        requireMatchingDownloadRepresentation(true, "high", "high")
        assertThrows(IOException::class.java) {
            requireMatchingDownloadRepresentation(true, "high", "low")
        }
        assertThrows(IOException::class.java) {
            requireMatchingDownloadRepresentation(true, null, "high")
        }
        assertThrows(IOException::class.java) {
            requireMatchingDownloadRepresentation(true, "high", null)
        }
    }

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
