package app.n_zik.android.playback.services.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionMetadataFallbacksTest {
    @Test
    fun `needsFallback is true for null blank and literal-null texts`() {
        assertTrue(SessionMetadataFallbacks.needsFallback(null))
        assertTrue(SessionMetadataFallbacks.needsFallback(""))
        assertTrue(SessionMetadataFallbacks.needsFallback("   "))
        assertTrue(SessionMetadataFallbacks.needsFallback("null"))
    }

    @Test
    fun `needsFallback is false for present texts`() {
        assertFalse(SessionMetadataFallbacks.needsFallback("Artist"))
        assertFalse(SessionMetadataFallbacks.needsFallback("Unknown Artist"))
        assertFalse(SessionMetadataFallbacks.needsFallback("nullified"))
        assertFalse(SessionMetadataFallbacks.needsFallback("title:with:colons"))
    }

    @Test
    fun `playback retains real tags with the same text as generated labels`() {
        val tags = listOf("Unknown Title", "Artiste inconnu", "Unknown Album")
        for (tag in tags) {
            assertEquals(tag, SessionMetadataFallbacks.playbackTag(tag, generated = false))
            assertNull(SessionMetadataFallbacks.playbackTag(tag, generated = true))
        }
        assertNull(SessionMetadataFallbacks.playbackTag(null, generated = false))
        assertNull(SessionMetadataFallbacks.playbackTag("  ", generated = false))
    }
}
