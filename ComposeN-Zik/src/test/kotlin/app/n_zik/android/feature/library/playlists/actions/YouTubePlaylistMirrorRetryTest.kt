package app.n_zik.android.feature.library.playlists.actions

import app.n_zik.android.data.sync.withSyncRetry

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class YouTubePlaylistMirrorRetryTest {
    @Test
    fun `a network failure retries the same mirror until it recovers`() = runTest {
        var attempts = 0
        val result = withSyncRetry(shouldRetry = { it is IOException }) {
            if (++attempts == 1) throw IOException("connection lost")
            "recovered"
        }
        assertEquals("recovered", result)
        assertEquals(2, attempts)
    }

    @Test
    fun `ownership refusal and cancellation stop attempts immediately`() = runTest {
        var attempts = 0
        assertFalse(withSyncRetry { attempts++; false })
        assertEquals(1, attempts)
        try {
            withSyncRetry { attempts++; throw CancellationException() }
        } catch (_: CancellationException) {
            assertEquals(2, attempts)
            return@runTest
        }
        error("Cancellation was swallowed")
    }
}
