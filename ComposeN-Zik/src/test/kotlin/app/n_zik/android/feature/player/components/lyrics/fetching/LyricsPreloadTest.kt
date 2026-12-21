package app.n_zik.android.feature.player.components.lyrics.fetching

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.lrclib.LrcLib

class LyricsPreloadTest {
    @Test
    fun `wifi loss during an empty LrcLib lookup interrupts preload before KuGou and permits retry`() = runTest {
        var eligible = true
        var searches = 0
        var fallbacks = 0
        val worker = LyricsFetchWorker(
            searchLrcLib = { _, _, _, _ ->
                if (++searches == 1) eligible = false
                Result.success(LrcLib.LyricsVariants(null, null))
            },
            kuGouLyrics = { _, _, _ ->
                fallbacks++
                Result.success(null)
            },
        )
        suspend fun preload() = worker.preload(
            LyricsType.Synced, setOf(LyricsProvider.LrcLib, LyricsProvider.KuGou),
            "abcdefghijk", "Artist", "Title", 3000L, eligible = { eligible },
        )
        assertTrue(runCatching { preload() }.exceptionOrNull() is LyricsPreloadInterrupted)
        assertEquals(0, fallbacks)
        eligible = true
        assertEquals(null, preload())
        assertEquals(1, fallbacks)
    }
}
