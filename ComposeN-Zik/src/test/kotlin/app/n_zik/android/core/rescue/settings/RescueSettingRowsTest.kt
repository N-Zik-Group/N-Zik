package app.n_zik.android.core.rescue.settings

import android.content.SharedPreferences
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class RescueSettingRowsTest {
    @Test
    fun `invalid backup identity cannot fall back to plain preferences`() {
        val plain = mockk<SharedPreferences.Editor>(relaxed = true)
        val encrypted = mockk<SharedPreferences.Editor>(relaxed = true)
        val rows = listOf(Triple("String", "githubBackupIdentity", "invalid"))

        val result = RescueSettingRows.applySettingRows(rows, plain, null, strictValues = false) { _, _ ->
            error("Identity must never reach storage preferences")
        }
        assertEquals(0, result.imported)
        assertEquals(1, result.encryptedSkipped)

        val failure = assertThrows(IllegalArgumentException::class.java) {
            RescueSettingRows.applySettingRows(rows, plain, encrypted, strictValues = false) { _, _ ->
                error("Identity must never reach storage preferences")
            }
        }
        assertEquals("Invalid GitHub identity", failure.message)
        verify(exactly = 0) { plain.putString("githubBackupIdentity", any()) }
        verify(exactly = 0) { encrypted.putString("githubBackupIdentity", any()) }
    }
}
