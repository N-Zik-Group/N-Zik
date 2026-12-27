package app.n_zik.android.data.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayTitleTest {
    @Test fun explicitMetadataDoesNotScrollWithTheShortcutTitle() {
        for (marker in listOf("e:", "E:", "modified:e:", "modified:🅴 ", "e:🅴 ", "e:🅴🅴 ", "🅴️ ")) {
            val result = (marker + "The After Party: live").displayTitle()
            assertEquals(DisplayTitle("The After Party: live", true), result)
            assertEquals("🅴 The After Party: live", result.plainLabel)
        }
    }

    @Test fun preserveInternalSymbolsAndRespectManualClear() {
        val title = "Live: 🅴 Mix"
        assertEquals(DisplayTitle(title, false), title.displayTitle())
        val cleared = encodeModifiedSongTitle(EXPLICIT_CLEAR_PREFIX, "🅴 Title")
        assertEquals(DisplayTitle("Title", false), cleared.displayTitle())
    }
}
