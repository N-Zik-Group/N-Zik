package app.n_zik.android.feature.player.components.lyrics.karaoke

import app.n_zik.android.feature.lyrics.options.LyricsAlignment
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KaraokeLineAlignmentTest {
    @Test
    fun `voice position overrides chorus centering only when enabled`() {
        val line = KaraokeLine(0L, "A", emptyList())
        val chorus = line.copy(isBackground = true)
        val fallback = LyricsAlignment.Right
        assertEquals(fallback, line.effectiveAlignment(fallback, true))
        assertEquals(LyricsAlignment.Center, chorus.effectiveAlignment(fallback, true))
        assertEquals(LyricsAlignment.Center, line.copy(agent = "v1000").effectiveAlignment(fallback, true))
        assertEquals(LyricsAlignment.Left, chorus.copy(agent = "v1").effectiveAlignment(fallback, true))
        assertEquals(LyricsAlignment.Right, chorus.copy(agent = "v2").effectiveAlignment(LyricsAlignment.Left, true))
        assertEquals(fallback, chorus.copy(agent = "v1").effectiveAlignment(fallback, false))
    }
}
