package app.n_zik.android.core.rescue.files

import java.io.ByteArrayOutputStream
import java.io.File
import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.profiles.preferences.activeProfileKey

class RescueDiagnosticLogsTest {
    @TempDir
    lateinit var tmp: File

    private lateinit var filesDir: File
    private lateinit var previousProfile: String
    private lateinit var context: Context
    private val resolver = mockk<ContentResolver>()
    private val uri = mockk<Uri>()

    @BeforeEach
    fun setup() {
        filesDir = tmp.resolve("files").apply { mkdir() }
        filesDir.resolve(PROFILE_NAMES_FILE_NAME).writeText("work\nhome\n")
        val databaseDir = tmp.resolve("databases").apply { mkdir() }
        val preferences = mockk<SharedPreferences> {
            every { getString(activeProfileKey, DEFAULT_PROFILE_ID) } returns DEFAULT_PROFILE_ID
        }
        context = mockk()
        every { context.filesDir } returns filesDir
        every { context.getDatabasePath("data.db") } returns databaseDir.resolve("data.db")
        every { context.getSharedPreferences("profile_preferences", Context.MODE_PRIVATE) } returns preferences
        every { context.contentResolver } returns resolver
        RescueFiles.initialize(context)
        previousProfile = RescueFiles.rescueTargetProfile()
        RescueFiles.setRescueProfile("work")
    }

    @AfterEach
    fun restoreProfile() {
        RescueFiles.setRescueProfile(previousProfile)
    }

    @Test
    fun `export falls back only while the profile diagnostics directory is absent`() {
        val historical = filesDir.resolve("logs").apply { mkdir() }
        historical.resolve("N-Zik_crash_log.txt").writeText("legacy crash")
        historical.resolve("N-Zik_log.txt").writeText("legacy debug")
        val output = ByteArrayOutputStream()
        every { resolver.openOutputStream(uri) } returns output

        assertTrue(RescueFiles.hasLogs(context))
        assertFalse(RescueFiles.hasLogs(context, includeHistorical = false))
        assertTrue(RescueFiles.exportCrashLogs(context, uri).getOrThrow())
        assertEquals(
            "=== CRASH LOG ===\nlegacy crash\n\n=== DEBUG LOG ===\nlegacy debug",
            output.toString(Charsets.UTF_8.name()),
        )

        output.reset()
        val diagnostics = filesDir.resolve("profiles/work/diagnostics").apply { mkdirs() }
        assertFalse(RescueFiles.hasLogs(context))
        assertFalse(RescueFiles.exportCrashLogs(context, uri).getOrThrow())
        verify(exactly = 1) { resolver.openOutputStream(uri) }

        diagnostics.resolve("N-Zik_log.txt").writeText("work debug")
        assertTrue(RescueFiles.hasLogs(context, includeHistorical = false))
        assertTrue(RescueFiles.exportCrashLogs(context, uri).getOrThrow())
        assertEquals("=== DEBUG LOG ===\nwork debug", output.toString(Charsets.UTF_8.name()))
    }

    @Test
    fun `export fails when the SAF provider returns no stream`() {
        val historical = filesDir.resolve("logs").apply { mkdir() }
        historical.resolve("N-Zik_log.txt").writeText("legacy debug")
        every { resolver.openOutputStream(uri) } returns null

        val failure = RescueFiles.exportCrashLogs(context, uri).exceptionOrNull()

        assertEquals("Failed to open output stream for log export", failure?.message)
    }

    @Test
    fun `delete removes only the selected profile diagnostic log files`() {
        val diagnostics = filesDir.resolve("profiles/work/diagnostics").apply { mkdirs() }
        val crash = diagnostics.resolve("N-Zik_crash_log.txt").apply { writeText("work crash") }
        val debug = diagnostics.resolve("N-Zik_log.txt").apply { writeText("work debug") }
        val unrelated = diagnostics.resolve("keep.txt").apply { writeText("unrelated") }
        val historical = filesDir.resolve("logs").apply { mkdir() }
            .resolve("N-Zik_log.txt").apply { writeText("legacy debug") }
        val otherProfile = filesDir.resolve("profiles/home/diagnostics").apply { mkdirs() }
            .resolve("N-Zik_log.txt").apply { writeText("home debug") }

        RescueFiles.deleteLogs(context).getOrThrow()

        assertFalse(crash.exists())
        assertFalse(debug.exists())
        assertEquals("unrelated", unrelated.readText())
        assertEquals("legacy debug", historical.readText())
        assertEquals("home debug", otherProfile.readText())
    }
}
