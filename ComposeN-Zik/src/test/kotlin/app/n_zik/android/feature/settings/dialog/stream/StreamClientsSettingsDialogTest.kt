package app.n_zik.android.feature.settings.dialog.stream

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StreamClientsSettingsDialogTest {
    @Test
    fun `valid duplicate clients stay in stored order before missing defaults`() {
        val defaults = StreamClientsSettingsDialog.parseOrder("")
        val stored = """["mobile","unknown","android","mobile"]"""
        val prefix = listOf("mobile", "android", "mobile")
        assertEquals(prefix + defaults.filterNot { it in prefix }, StreamClientsSettingsDialog.parseOrder(stored))
        assertEquals("web_remix", defaults.first())
        for (raw in listOf("[]", "[", """["unknown"]""")) {
            assertEquals(defaults, StreamClientsSettingsDialog.parseOrder(raw))
        }
    }
}
