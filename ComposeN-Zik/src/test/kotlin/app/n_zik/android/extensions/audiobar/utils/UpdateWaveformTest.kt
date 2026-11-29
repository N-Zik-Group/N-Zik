package app.n_zik.android.extensions.audiobar.utils

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Manual refresh reports the extraction outcome and preserves the last complete waveform on failure. */
class UpdateWaveformTest {

    @Test
    fun `a failed refresh skips the stored samples and preserves them for playback`(@TempDir tempDir: File) = runTest {
        val waveformDir = File(tempDir, "waveforms").apply { mkdirs() }
        val savedFile = File(waveformDir, "media-update-test.json")
        savedFile.writeText(Gson().toJson(List(150) { it }))

        val context = mockk<Context>()
        every { context.filesDir } returns tempDir
        every { context.cacheDir } returns tempDir
        // The waveform dir is profile-aware (spec-profile-data-separation): the active profile
        // and its sharing flags come from the plain profile_preferences store.
        val profilePrefs = mockk<SharedPreferences>()
        every { profilePrefs.getString(any(), any()) } returns null
        every { profilePrefs.getBoolean(any(), any()) } returns false
        every { context.getSharedPreferences(any(), any()) } returns profilePrefs

        val result = WaveformExtractor.updateWaveform(context, "media-update-test", emptyList())

        assertEquals(WaveformResult.NoCache, result)
        assertTrue(savedFile.exists())
        assertEquals(Gson().toJson(List(150) { it }), savedFile.readText())
    }
}
