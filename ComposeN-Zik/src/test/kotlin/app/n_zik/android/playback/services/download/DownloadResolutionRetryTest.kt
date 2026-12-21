package app.n_zik.android.playback.services.download

import java.io.IOException
import java.net.SocketTimeoutException

import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import app.n_zik.android.playback.services.sabr.SabrAttestationRejectedException
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.streaming.CachedStreamUrl
import app.n_zik.android.playback.services.streaming.PlaybackTransportSession
import app.n_zik.android.playback.services.streaming.PlaybackTransportSessionChangedException
import app.n_zik.android.playback.services.streaming.StreamNetworkScope
import app.n_zik.android.playback.services.streaming.StreamUrlCache
import app.n_zik.innertube.session.YouTubeSession
import com.metrolist.innertubex.extraction.AudioQuality
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.playback.exceptions.ExplicitContentException

class DownloadResolutionRetryTest {
    @Test
    fun `download URLs require the same live network proxy and transport owner`() {
        val retry = DownloadCdnRetry()
        val scope = StreamNetworkScope(mockk(), null, 2L, 3L)
        val cached = stream("url", "client").copy(downloadScope = scope)
        assertTrue(retry.canReuse(cached, scope.copy()))
        assertFalse(retry.canReuse(cached, scope.copy(network = mockk())))
        assertFalse(retry.canReuse(cached, scope.copy(network = null)))
        assertFalse(retry.canReuse(cached, scope.copy(proxy = mockk())))
        assertFalse(retry.canReuse(cached, scope.copy(transportGeneration = 3L)))
        assertFalse(retry.canReuse(cached, scope.copy(accountGeneration = 4L)))
    }

    @Test
    fun `a cold cache hit does not consume any of the three extractor resolutions`() {
        val retry = DownloadCdnRetry()
        val cached = stream("cached", "cold-client")
        val streams = listOf(stream("first", "first-client"), stream("second", "second-client"), stream("third", "third-client"))
        val statuses = listOf(401, 403, 410, 404)
        val refreshes = mutableListOf<Pair<Int, String>>()
        val extractionExclusions = mutableListOf<Set<String>>()
        var selected = cached
        var opens = 0

        val failure = assertThrows(DownloadCdnRejection::class.java) {
            retry.open(
                checkOwner = {},
                open = {
                    if (opens > 0) {
                        extractionExclusions += clientsForResolution(retry)
                        selected = streams[opens - 1]
                    }
                    throw httpResponse(statuses[opens++])
                },
                currentStream = { selected },
                beforeRefresh = { stream, error ->
                    checkNotNull(stream)
                    checkNotNull(error)
                    assertFalse(retry.acceptsCached(stream))
                    refreshes += error.status to error.client
                },
            )
        }
        assertEquals(4, opens)
        assertEquals(listOf(401 to "cold-client", 403 to "first-client", 410 to "second-client", 404 to "third-client"), refreshes)
        assertEquals(
            listOf(setOf("cold-client"), setOf("cold-client", "first-client"), setOf("cold-client", "first-client")),
            extractionExclusions,
        )
        assertEquals(404, failure.status)
        assertEquals("third-client", failure.client)
        assertSame(failure, assertThrows(IOException::class.java) {
            retry.open({}, { throw AssertionError("Media3 cannot reopen a terminal rejection") }, { selected }) { _, _ -> }
        })
    }

    @Test
    fun `retry reuses another publication without invalidating it`() {
        val retry = DownloadCdnRetry()
        val cache = StreamUrlCache()
        val rejected = stream("old", "client")
        val published = stream("new", "other-client")
        val quality = AudioQuality.HIGH
        cache.put("video", rejected, quality, 100, cache.generation("video"))
        var current = rejected
        var opens = 0
        val result = retry.open(
            checkOwner = {},
            open = {
                if (++opens == 1) {
                    cache.put("video", published, quality, 100, cache.generation("video"))
                    throw httpResponse(403)
                }
                current = checkNotNull(cache["video", quality])
                assertTrue(retry.acceptsCached(current))
                current
            },
            currentStream = { current },
            beforeRefresh = { stream, _ -> assertFalse(cache.invalidateIfCurrent("video", checkNotNull(stream))) },
        )
        assertSame(published, result)
        assertSame(published, cache["video", quality])
        assertFalse(retry.acceptsCached(rejected.copy()))
    }

    @Test
    fun `CDN recovery requires a local stream and a live owner with no fatal failure`() {
        val cdn = httpResponse(403)
        val stream = stream("old", "client")
        val cancellation = IOException("interrupted", CancellationException("Worker cancelled"))
        val refusal = mockk<ExplicitContentException>()
        every { refusal.cause } returns cdn
        val fatal = IOException("refused", refusal)
        for ((failure, candidate) in listOf(cdn to null, cancellation to stream, fatal to stream, httpResponse(500) to stream)) {
            assertSame(failure, assertThrows(IOException::class.java) {
                DownloadCdnRetry().open({}, { throw failure }, { candidate }) { _, _ ->
                    throw AssertionError("No refresh for $failure")
                }
            })
        }

        val ownerChanged = IOException("The download owner changed")
        var isOwnerCurrent = true
        val result = assertThrows(IOException::class.java) {
            DownloadCdnRetry().open(
                checkOwner = { if (!isOwnerCurrent) throw ownerChanged },
                open = {
                    isOwnerCurrent = false
                    throw cdn
                },
                currentStream = { stream },
                beforeRefresh = { _, _ -> throw AssertionError("A stale owner cannot change the URL cache") },
            )
        }
        assertSame(ownerChanged, result)
    }

    @Test
    fun `a CDN retry cannot append a changed representation or restart a verified partial`() {
        val retry = DownloadCdnRetry()
        val stream = stream("old", "client")
        var opens = 0
        val attempt = {
            retry.open(
                checkOwner = {},
                open = {
                    if (++opens == 1) throw httpResponse(403)
                    requireMatchingDownloadRepresentation(true, "low", "high")
                },
                currentStream = { stream },
                beforeRefresh = { _, _ -> },
            )
        }
        val failure = assertThrows(IOException::class.java) { attempt() }
        assertFalse(failure is DownloadRepresentationMismatch)
        assertSame(failure, assertThrows(IOException::class.java) { attempt() })
        assertEquals(2, opens)
    }

    @Test
    fun `restored range mismatch keeps the existing 416 repair path`() {
        val failure = DownloadRepresentationMismatch(httpResponse(416))
        val result = assertThrows(DownloadRepresentationMismatch::class.java) {
            DownloadCdnRetry().open({}, { throw failure }, { stream("old", "client") }) { _, _ ->
                throw AssertionError("416 range mismatch cannot train the CDN client exclusions")
            }
        }
        assertSame(failure, result)
    }

    @Test
    fun `a restored range restart keeps the CDN resolution budget already spent`() {
        val retry = DownloadCdnRetry()
        val stream = stream("old", "client")
        var opens = 0
        assertThrows(DownloadRepresentationMismatch::class.java) {
            retry.open(
                checkOwner = {},
                open = {
                    clientsForResolution(retry)
                    if (++opens == 1) throw httpResponse(401)
                    throw DownloadRepresentationMismatch(httpResponse(416))
                },
                currentStream = { stream },
                beforeRefresh = { _, _ -> },
            )
        }

        retry.onRestoredRangeDiscarded()
        val failure = assertThrows(DownloadCdnRejection::class.java) {
            retry.open(
                checkOwner = {},
                open = {
                    assertEquals(setOf("client"), clientsForResolution(retry))
                    opens++
                    throw httpResponse(410)
                },
                currentStream = { stream("fresh", "other-client") },
                beforeRefresh = { _, _ -> },
            )
        }
        assertEquals(410, failure.status)
        assertEquals(3, opens)
    }

    @Test
    fun `SABR attestation refresh runs before the next extraction`() {
        val retry = DownloadCdnRetry()
        val trace = mutableListOf<String>()
        retry.open(
            checkOwner = {},
            open = {
                if (trace.isEmpty()) throw DownloadSabrRefresh(SabrAttestationRejectedException()) { trace += "attestation" }
                assertTrue(retry.preferSabr())
                assertTrue(clientsForResolution(retry).isEmpty())
                trace += "bootstrap"
            },
            currentStream = { null },
            beforeRefresh = { _, _ -> trace += "closed" },
        )
        assertEquals(listOf("closed", "attestation", "bootstrap"), trace)
    }

    @Test
    fun `real SABR expiry after proactive renewal can use the third normal extraction`() {
        val retry = DownloadCdnRetry()
        repeat(2) { clientsForResolution(retry) }
        repeat(3) { assertEquals(emptySet<String>(), retry.beforeSabrRenewal {}) }
        assertNull(retry.beforeSabrRenewal {})
        assertTrue(retry.hasRemainingResolutions())

        val trace = mutableListOf<String>()
        val expiredAgain = DownloadSabrRefresh(SabrBootstrapExpiredException(), null)
        var opens = 0
        val failure = assertThrows(DownloadSabrRefresh::class.java) {
            retry.open(
                checkOwner = {},
                open = {
                    when (opens++) {
                        0 -> throw DownloadSabrRefresh(SabrAttestationRejectedException()) { trace += "attestation" }
                        1 -> {
                            assertTrue(retry.preferSabr())
                            assertEquals(emptySet<String>(), clientsForResolution(retry))
                            trace += "bootstrap"
                            throw expiredAgain
                        }
                        else -> error("Exhausted SABR recovery tried another extraction")
                    }
                },
                currentStream = { null },
                beforeRefresh = { _, _ -> trace += "closed" },
            )
        }

        assertSame(expiredAgain, failure)
        assertEquals(listOf("closed", "attestation", "bootstrap"), trace)
        assertFalse(retry.hasRemainingResolutions())
    }

    @Test
    fun `proactive allowance keeps owner validation and excluded clients after the normal ceiling`() {
        val retry = DownloadCdnRetry()
        val ownerChanged = PlaybackTransportSessionChangedException()
        var opens = 0
        retry.open(
            checkOwner = {},
            open = {
                clientsForResolution(retry)
                if (opens++ == 0) throw httpResponse(403)
            },
            currentStream = { stream("expired", "rejected-client") },
            beforeRefresh = { _, _ -> },
        )
        assertEquals(setOf("rejected-client"), clientsForResolution(retry))
        assertFalse(retry.hasRemainingResolutions())
        assertSame(ownerChanged, assertThrows(PlaybackTransportSessionChangedException::class.java) {
            retry.beforeSabrRenewal { throw ownerChanged }
        })
        repeat(3) { assertEquals(setOf("rejected-client"), retry.beforeSabrRenewal {}) }
        assertNull(retry.beforeSabrRenewal {})
    }

    private fun stream(url: String, client: String) = CachedStreamUrl(url, emptyMap(), client)

    private fun clientsForResolution(retry: DownloadCdnRetry): Set<String> =
        // Match Media3's synchronous resolving callback used by the download factory.
        runBlocking { retry.beforeExtraction {} }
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
    fun `wrapped coroutine cancellation does not trigger a retry`() {
        val cancellation = IOException("Request cancelled", CancellationException("Cancelled"))
        assertSame(cancellation, assertThrows(IOException::class.java) {
            resolveDownloadWithRetry(
                resolve = { throw cancellation },
                beforeRetry = { throw AssertionError("Cancellation must not resolve again") },
                onFailure = { throw AssertionError("Cancellation is not a resolution failure") },
            )
        })
    }

    @Test
    fun `recreated download source still uses the original account session`() {
        var current = PlaybackTransportSession(1L, 1L, YouTubeSession(null, null, null, null))
        val retry = DownloadCdnRetry(captureSession = { current })
        retry.validateSession()

        current = current.copy(accountGeneration = 2L)

        assertThrows(PlaybackTransportSessionChangedException::class.java) { retry.validateSession() }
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
