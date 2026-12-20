package app.n_zik.android.components.dialog.settings.stream

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup.Outcome
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.utils.coroutines.NzikDispatchers

@UnstableApi
class ClearAudioCacheOffMainTest {
    @Test
    fun `a reader defers cleanup until idle off the caller thread`() = runBlocking {
        val caller = Thread.currentThread()
        val cache = mockk<Cache>()
        val reader = StreamingCacheReaders.acquire(cache, "song")
        var attempts = 0
        withContext(NzikDispatchers.DATA) {
            clearAudioCache({ true }) {
                assertNotEquals(caller, Thread.currentThread())
                attempts++
                StreamingCacheReaders.ifIdle(cache, setOf("song")) { Outcome.COMPLETED }
                    ?: Outcome.BUSY.also { reader.close() }
            }
        }
        assertEquals(2, attempts)
    }

    @Test
    fun `a replacement binding cancels the retry`() = runBlocking {
        var attempts = 0
        clearAudioCache({ attempts == 0 }) {
            attempts++
            Outcome.BUSY
        }
        assertEquals(1, attempts)
    }
}
