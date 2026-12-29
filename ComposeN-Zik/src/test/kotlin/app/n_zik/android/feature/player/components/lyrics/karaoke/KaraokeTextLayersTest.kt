package app.n_zik.android.feature.player.components.lyrics.karaoke

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KaraokeTextLayersTest {
    private val line = KaraokeLine(
        timeMs = 0L,
        text = "Oh, oh!",
        words = listOf(KaraokeWord("Oh", 0L, 1000L), KaraokeWord("oh", 1100L, 1500L)),
    )
    private val starts = requireNotNull(karaokeWordStarts(line))
    private val accent = Color.Yellow
    private val inactive = Color.Gray

    @Test
    fun longWordsFadeOnlyUntilSungAndShortWordsStaySolid() {
        val halfway = karaokeInactiveText(line, line.text, false, starts, 500L, inactive, accent)
        assertEquals(line.text, halfway.text)
        assertEquals(inactive.copy(alpha = 0.5f), halfway.spanStyles.first().item.color)
        val second = karaokeInactiveText(line, line.text, false, starts, 1200L, inactive, accent)
        assertEquals(Color.Transparent, second.spanStyles.first().item.color)
        assertEquals(inactive, second.spanStyles.single { it.start == 4 }.item.color)
    }

    @Test
    fun allLayersKeepPunctuationAndTranslationOffsets() {
        val visible = line.text + "\nTranslated"
        val background = karaokeInactiveText(line, visible, true, starts, 500L, inactive, accent)
        val foreground = karaokeForegroundText(line, visible, starts, 500L, accent)
        val glow = karaokeGlowText(line, visible, starts, 500L, accent, Density(1f))
        assertEquals(visible, background.text)
        assertEquals(visible, foreground.text)
        assertEquals(visible, glow.text)
        assertEquals(line.text.length, background.spanStyles.last().start)
        assertEquals(listOf(0, 4), foreground.spanStyles.map { it.start })
        assertNotNull(glow.spanStyles.first().item.shadow)
        assertNull(glow.spanStyles.last().item.shadow)
        assertEquals(Color.Transparent, glow.spanStyles.last().item.color)
    }

    @Test
    fun replacedTextDoesNotReconstructTheTimedOriginal() {
        val background = karaokeInactiveText(line, "New", false, null, 1300L, inactive, accent)
        val foreground = karaokeForegroundText(line, "New", null, 1300L, accent)
        assertEquals("New", background.text)
        assertEquals(inactive, background.spanStyles.single().item.color)
        assertEquals("New", foreground.text)
        assertTrue(foreground.spanStyles.isEmpty())
    }
}
