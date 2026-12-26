package app.n_zik.android.core.network.client

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.session.YouTubeSession

class VisitorSessionTest {
    private val session = YouTubeSession(null, null, null, null)

    @Test
    fun `caller cancellation never triggers another request`() =
        runTest {
            var calls = 0
            val job =
                launch {
                    fetchVisitorForSession(session, { session }) {
                        calls++
                        cancel()
                        throw CancellationException()
                    }
                }
            job.join()
            assertTrue(job.isCancelled)
            assertEquals(1, calls)
        }

    @Test
    fun `transport interruption allows a single retry in the same session`() =
        runTest {
            var calls = 0
            val data =
                fetchVisitorForSession(session, { session }) {
                    if (++calls == 1) throw CancellationException()
                    "fresh"
                }
            assertEquals("fresh", data)
            assertEquals(2, calls)
        }

    @Test
    fun `two transport interruptions exhaust the retry budget`() =
        runTest {
            var calls = 0
            val data =
                fetchVisitorForSession(session, { session }) {
                    calls++
                    throw CancellationException()
                }
            assertNull(data)
            assertEquals(2, calls)
        }

    @Test
    fun `session changes invalidate both stale responses and retries`() =
        runTest {
            for (interrupted in listOf(true, false)) {
                var active = session
                var calls = 0
                val data =
                    fetchVisitorForSession(session, { active }) {
                        calls++
                        active = session.copy(visitorData = "replacement")
                        if (interrupted) throw CancellationException()
                        "stale"
                    }
                assertEquals("replacement", data)
                assertEquals(1, calls)
            }
        }
}
